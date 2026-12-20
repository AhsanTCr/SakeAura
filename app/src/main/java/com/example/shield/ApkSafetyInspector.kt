package com.example.shield

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

sealed class ApkInspectionResult {
    data class Safe(
        val filePath: String,
        val fileName: String,
        val sourceUrl: String,
        val packageName: String,
        val appLabel: String,
        val versionName: String,
        val sha256Short: String,
        val sizeBytes: Long,
        val passedChecks: List<String>
    ) : ApkInspectionResult()

    data class Rejected(
        val fileName: String,
        val sourceUrl: String,
        val reason: String,
        val packageName: String? = null
    ) : ApkInspectionResult()
}

object ApkSafetyInspector {

    private val BLOCKED_PACKAGE_EXACT = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "org.mozilla.focus",
        "com.brave.browser",
        "com.brave.browser_beta",
        "com.brave.browser_nightly",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.opera.gx",
        "com.opera.touch",
        "com.microsoft.emmx",
        "com.sec.android.app.sbrowser",
        "com.vivaldi.browser",
        "com.duckduckgo.mobile.android",
        "org.torproject.torbrowser",
        "org.torproject.android",
        "com.kiwibrowser.browser",
        "com.kiwibrowser.browser.dev",
        "mark.via.gp",
        "mark.via",
        "com.uc.browser.en",
        "com.UCMobile.intl",
        "com.cloudmosa.puffinFree",
        "com.alohamobile.browser",
        "com.yandex.browser",
        "com.mi.globalbrowser",
        "com.huawei.browser",
        "com.heytap.browser",
        "org.bromite.bromite",
        "org.cromite.cromite",
        "org.fdroid.fdroid",
        "com.aurora.store",
        "com.apkmirror.helper.prod",
        "com.apkpure.aegon",
        "cm.aptoide.pt",
        "com.uptodown",
        "com.android.vending"
    )

    private val BLOCKED_PACKAGE_SUBSTRINGS = listOf(
        "browser", "webbrowser", "incognito", "torbrowser", "proxy", "unblock",
        "vpn", "wireguard", "openvpn", "apkmirror", "apkpure", "aptoide",
        "fdroid", "happymod", "aurora.store", "browser.mini", "browser.fast"
    )

    private val DANGEROUS_MANIFEST_TOKENS = listOf(
        "android.permission.BIND_VPN_SERVICE",
        "android.net.VpnService"
    )

    private val BROWSER_INDICATOR_TOKENS = listOf(
        "android.intent.category.APP_BROWSER",
        "android.app.role.BROWSER"
    )

    fun isBlockedPackageOrLabel(packageName: String, appLabel: String = ""): Boolean {
        val pkg = packageName.trim().lowercase(Locale.US)
        val lbl = appLabel.trim().lowercase(Locale.US)
        if (pkg.isBlank()) return true
        if (pkg in BLOCKED_PACKAGE_EXACT) return true
        if (BLOCKED_PACKAGE_SUBSTRINGS.any { pkg.contains(it) }) return true
        if (lbl.contains("browser") || lbl.contains("proxy") || lbl.contains("unblocker") ||
            lbl.contains("vpn") || lbl.contains("apk store") || lbl.contains("apkpure") ||
            lbl.contains("apkmirror") || lbl.contains("f-droid")
        ) {
            return true
        }
        return false
    }

    fun inspectManifestBytesForThreats(manifestBytes: ByteArray): String? {
        if (manifestBytes.isEmpty()) return "Empty or unreadable Android manifest."
        val utf8Text = String(manifestBytes, StandardCharsets.ISO_8859_1)
        val utf16Text = String(manifestBytes, StandardCharsets.UTF_16LE)

        fun containsToken(token: String): Boolean {
            return utf8Text.contains(token, ignoreCase = true) ||
                utf16Text.contains(token, ignoreCase = true)
        }

        for (token in DANGEROUS_MANIFEST_TOKENS) {
            if (containsToken(token)) {
                return "Declares a VPN or proxy tunnel service ($token)."
            }
        }
        for (token in BROWSER_INDICATOR_TOKENS) {
            if (containsToken(token)) {
                return "Registers as a web browser app ($token)."
            }
        }
        val hasBrowsable = containsToken("android.intent.category.BROWSABLE")
        val hasHttp = containsToken("http") && containsToken("https")
        val hasViewAction = containsToken("android.intent.action.VIEW")
        if (hasBrowsable && hasHttp && hasViewAction) {
            // Defense-in-depth: apps claiming generic VIEW+BROWSABLE+http+https often act as browsers
            if (containsToken("text/html") || containsToken("application/xhtml+xml")) {
                return "Registers as a handler for web pages (http/https + HTML)."
            }
        }
        return null
    }

    fun inspectApkFile(
        context: Context,
        apkFile: File,
        displayName: String,
        sourceUrl: String
    ): ApkInspectionResult {
        if (!apkFile.exists() || apkFile.length() < 1024L) {
            safeDelete(apkFile)
            return ApkInspectionResult.Rejected(
                fileName = displayName,
                sourceUrl = sourceUrl,
                reason = "Downloaded file is empty or corrupted."
            )
        }

        val lowerName = displayName.lowercase(Locale.US)
        if (!lowerName.endsWith(".apk")) {
            safeDelete(apkFile)
            return ApkInspectionResult.Rejected(
                fileName = displayName,
                sourceUrl = sourceUrl,
                reason = "Only standalone .apk files can be inspected safely."
            )
        }

        // 1. Validate APK archive structure and scan AndroidManifest.xml directly
        val manifestThreat = runCatching {
            ZipFile(apkFile).use { zip ->
                val manifestEntry = zip.getEntry("AndroidManifest.xml")
                    ?: return@use "Missing AndroidManifest.xml inside package."
                val manifestBytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
                inspectManifestBytesForThreats(manifestBytes)
            }
        }.getOrElse {
            "File is not a valid APK archive."
        }

        if (manifestThreat != null) {
            safeDelete(apkFile)
            return ApkInspectionResult.Rejected(
                fileName = displayName,
                sourceUrl = sourceUrl,
                reason = manifestThreat
            )
        }

        // 2. Parse PackageInfo via Android PackageManager
        val pm = context.packageManager
        val flags = PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_PERMISSIONS or
            PackageManager.GET_PROVIDERS
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }
        }.getOrNull()

        if (pkgInfo == null || pkgInfo.packageName.isNullOrBlank()) {
            safeDelete(apkFile)
            return ApkInspectionResult.Rejected(
                fileName = displayName,
                sourceUrl = sourceUrl,
                reason = "Unable to verify package metadata safely."
            )
        }

        val packageName = pkgInfo.packageName
        val appInfo = pkgInfo.applicationInfo?.apply {
            sourceDir = apkFile.absolutePath
            publicSourceDir = apkFile.absolutePath
        }
        val appLabel = runCatching {
            appInfo?.let { pm.getApplicationLabel(it)?.toString() }.orEmpty()
        }.getOrDefault("").ifBlank { packageName }
        val versionName = pkgInfo.versionName.orEmpty().ifBlank { "unknown" }

        if (isBlockedPackageOrLabel(packageName, appLabel)) {
            safeDelete(apkFile)
            return ApkInspectionResult.Rejected(
                fileName = displayName,
                sourceUrl = sourceUrl,
                reason = "Blocked browser, VPN, proxy, or app-store package ($packageName).",
                packageName = packageName
            )
        }

        val hasVpnService = pkgInfo.services.orEmpty().any { service ->
            service.permission == "android.permission.BIND_VPN_SERVICE"
        }
        if (hasVpnService) {
            safeDelete(apkFile)
            return ApkInspectionResult.Rejected(
                fileName = displayName,
                sourceUrl = sourceUrl,
                reason = "Blocked: app contains a VPN or proxy tunnel service.",
                packageName = packageName
            )
        }

        val sha256Short = computeShortSha256(apkFile)

        return ApkInspectionResult.Safe(
            filePath = apkFile.absolutePath,
            fileName = displayName,
            sourceUrl = sourceUrl,
            packageName = packageName,
            appLabel = appLabel,
            versionName = versionName,
            sha256Short = sha256Short,
            sizeBytes = apkFile.length(),
            passedChecks = listOf(
                "Valid APK structure",
                "Not a known browser or app store",
                "No VPN or proxy service declared",
                "No web-browser intent handler"
            )
        )
    }

    fun getQuarantineDir(context: Context): File {
        return File(context.cacheDir, "apk_quarantine").apply { mkdirs() }
    }

    fun safeDelete(file: File) {
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    private fun computeShortSha256(file: File): String {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }.take(16).uppercase(Locale.US)
        }.getOrDefault("UNVERIFIED")
    }
}
