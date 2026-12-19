package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class AccountUser(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String?
)

data class AccountAuthUiState(
    val user: AccountUser? = null,
    val isSigningIn: Boolean = false,
    val isSyncing: Boolean = false,
    val lastCloudSyncAt: Long = 0L,
    val syncedBookmarksCount: Int = 0,
    val syncedSitesCount: Int = 0,
    val statusMessage: String? = null
)

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class AccountAuthManager(context: Context) {

    private val appContext = context.applicationContext
    private val auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull()
    private val credentialManager: CredentialManager? by lazy {
        runCatching { CredentialManager.create(appContext) }.getOrNull()
    }

    private val _state = MutableStateFlow(AccountAuthUiState(user = runCatching { auth?.currentUser?.toAccountUser() }.getOrNull()))
    val state: StateFlow<AccountAuthUiState> = _state.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val current = runCatching { firebaseAuth.currentUser?.toAccountUser() }.getOrNull()
        _state.value = _state.value.copy(
            user = current,
            statusMessage = if (current == null) null else _state.value.statusMessage
        )
    }

    init {
        runCatching { auth?.addAuthStateListener(authListener) }
    }

    fun release() {
        runCatching { auth?.removeAuthStateListener(authListener) }
    }

    fun updateSyncStatus(
        isSyncing: Boolean,
        lastSyncAt: Long? = null,
        bookmarksCount: Int? = null,
        sitesCount: Int? = null,
        message: String? = null
    ) {
        val current = _state.value
        _state.value = current.copy(
            isSyncing = isSyncing,
            lastCloudSyncAt = lastSyncAt ?: current.lastCloudSyncAt,
            syncedBookmarksCount = bookmarksCount ?: current.syncedBookmarksCount,
            syncedSitesCount = sitesCount ?: current.syncedSitesCount,
            statusMessage = message
        )
    }

    fun attemptSilentSignIn(
        hostContext: Context,
        scope: CoroutineScope,
        onSignedIn: (AccountUser) -> Unit
    ) {
        val existing = auth?.currentUser?.toAccountUser()
        if (existing != null) {
            onSignedIn(existing)
            return
        }
        val activity = hostContext.findActivity() ?: return
        val clientId = runCatching { hostContext.getString(R.string.default_web_client_id) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return

        val cm = credentialManager ?: return
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        scope.launch {
            try {
                val credential = cm.getCredential(activity, request).credential
                if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                    val firebaseAuth = auth ?: return@launch
                    val authResult = firebaseAuth
                        .signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                        .await()
                    authResult.user?.toAccountUser()?.let { account ->
                        _state.value = _state.value.copy(user = account, statusMessage = "Signed in as ${account.email}")
                        onSignedIn(account)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d("Auth", "Silent Google Sign-In unavailable: ${e.message}")
            }
        }
    }

    fun signInWithGoogle(
        hostContext: Context,
        scope: CoroutineScope,
        onSuccess: (AccountUser) -> Unit,
        onError: (String) -> Unit
    ) {
        val firebaseAuth = auth ?: run {
            onError("Google Sign-In is unavailable in this build configuration.")
            return
        }
        val cm = credentialManager ?: run {
            onError("Google Sign-In is not supported on this Android version.")
            return
        }
        val activity = hostContext.findActivity() ?: run {
            onError("Unable to open Google Sign-In without an active screen.")
            return
        }
        val clientId = try {
            hostContext.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            onError("Google Sign-In configuration missing.")
            return
        }

        _state.value = _state.value.copy(isSigningIn = true, statusMessage = null)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        scope.launch {
            try {
                val credential = cm.getCredential(activity, request).credential
                if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                    val result = firebaseAuth
                        .signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                        .await()
                    val account = result.user?.toAccountUser()
                    if (account != null) {
                        _state.value = _state.value.copy(
                            user = account,
                            isSigningIn = false,
                            statusMessage = "Signed in • Sync ready"
                        )
                        onSuccess(account)
                    } else {
                        _state.value = _state.value.copy(isSigningIn = false)
                        onError("Sign-in succeeded but account details were unavailable.")
                    }
                } else {
                    _state.value = _state.value.copy(isSigningIn = false)
                    onError("Unexpected credential type returned.")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
                _state.value = _state.value.copy(isSigningIn = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Auth", "Google Sign-In failed", e)
                val msg = e.localizedMessage ?: "Google Sign-In failed. Please try again."
                _state.value = _state.value.copy(isSigningIn = false, statusMessage = msg)
                onError(msg)
            }
        }
    }

    fun signOut(scope: CoroutineScope, beforeSignOut: suspend () -> Unit = {}, onComplete: () -> Unit = {}) {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    beforeSignOut()
                    credentialManager?.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w("Auth", "Failed clearing credential state: ${e.message}")
                } finally {
                    runCatching { auth?.signOut() }
                    _state.value = AccountAuthUiState(user = null)
                    onComplete()
                }
            }
        }
    }

    private fun FirebaseUser.toAccountUser(): AccountUser = AccountUser(
        uid = uid,
        displayName = displayName?.takeIf { it.isNotBlank() } ?: email?.substringBefore('@') ?: "SakeAura User",
        email = email.orEmpty(),
        photoUrl = photoUrl?.toString()
    )
}
