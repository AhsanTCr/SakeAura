package com.example.auth

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

object DeviceAuthHelper {

    fun isDeviceSecure(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return runCatching { km.isDeviceSecure }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun createDeviceCredentialIntent(
        context: Context,
        title: String = "Unlock Incognito Tabs",
        description: String = "Verify your screen lock to view Incognito tabs"
    ): Intent? {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
        return runCatching {
            km.createConfirmDeviceCredentialIntent(title, description)
        }.getOrNull()
    }

    fun promptUnlockIncognito(
        context: Context,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        onLaunchConfirmCredentialIntent: (Intent) -> Unit
    ) {
        if (!isDeviceSecure(context)) {
            onError("No device screen lock set")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val builder = BiometricPrompt.Builder(context)
                    .setTitle("Unlock Incognito Tabs")
                    .setSubtitle("Confirm your fingerprint, face, or device PIN")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else {
                    @Suppress("DEPRECATION")
                    builder.setDeviceCredentialAllowed(true)
                }

                val executor = ContextCompat.getMainExecutor(context)
                val cancelSignal = CancellationSignal()
                builder.build().authenticate(
                    cancelSignal,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT
                            ) {
                                val intent = createDeviceCredentialIntent(context)
                                if (intent != null) {
                                    onLaunchConfirmCredentialIntent(intent)
                                    return
                                }
                            }
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                                errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                            ) {
                                onError(errString?.toString().orEmpty().ifBlank { "Authentication failed" })
                            }
                        }
                    }
                )
                return
            } catch (_: Throwable) {
                // Fall back to Keyguard confirm credential intent
            }
        }

        val credentialIntent = createDeviceCredentialIntent(context)
        if (credentialIntent != null) {
            onLaunchConfirmCredentialIntent(credentialIntent)
        } else {
            onError("Unable to open device lock screen")
        }
    }
}
