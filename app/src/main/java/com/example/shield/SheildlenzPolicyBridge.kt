package com.example.shield

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Optional same-author signature bridge for Sheildlenz companion sync.
 * Operates gracefully without requiring Sheildlenz to be installed.
 */
object SheildlenzPolicyBridge {
    private const val COMPANION_PACKAGE = "com.ahsan.tcr.sheildlenz"
    private val POLICY_URI = Uri.parse("content://com.ahsan.tcr.sheildlenz.policy/blocked_domains")

    data class CompanionStatus(
        val isCompanionInstalled: Boolean,
        val isSignatureTrusted: Boolean,
        val syncedDomainCount: Int
    )

    fun checkCompanionSignatureTrust(context: Context): CompanionStatus {
        val pm = context.packageManager
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(COMPANION_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(COMPANION_PACKAGE, 0)
            }
        }.isSuccess

        if (!installed) {
            return CompanionStatus(isCompanionInstalled = false, isSignatureTrusted = false, syncedDomainCount = 0)
        }

        val sigMatch = pm.checkSignatures(context.packageName, COMPANION_PACKAGE) ==
            PackageManager.SIGNATURE_MATCH
        return CompanionStatus(
            isCompanionInstalled = true,
            isSignatureTrusted = sigMatch,
            syncedDomainCount = 0
        )
    }

    suspend fun fetchSyncedDomainsIfTrusted(context: Context): Pair<CompanionStatus, Set<String>> =
        withContext(Dispatchers.IO) {
            val status = checkCompanionSignatureTrust(context)
            if (!status.isSignatureTrusted) {
                return@withContext status to emptySet()
            }
            val domains = mutableSetOf<String>()
            runCatching {
                context.contentResolver.query(POLICY_URI, arrayOf("domain"), null, null, null)?.use { cursor ->
                    val colIdx = cursor.getColumnIndex("domain")
                    if (colIdx >= 0) {
                        while (cursor.moveToNext()) {
                            val domain = cursor.getString(colIdx)?.trim()?.lowercase().orEmpty()
                            if (domain.isNotBlank()) domains.add(domain)
                        }
                    }
                }
            }
            status.copy(syncedDomainCount = domains.size) to domains
        }
}
