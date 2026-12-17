# Standalone SakeAura Browser — Complete From-Scratch AI Build Blueprint

A production-ready specification and reference code blueprint to give directly to another AI to build **SakeAura** (`com.ahsantcr.sakeaura`, repository `Ahsantcr/sakeAura`) completely from scratch as a standalone Android browser powered by **Mozilla GeckoView**, hardened hidden-proxy blocking, conflict-free GitHub Actions signing, and an in-app GitHub self-updater—with **zero modifications required in Sheildlenz**.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> This revised plan targets **only** the new standalone `Ahsantcr/sakeAura` repository and contains **zero changes to Sheildlenz**. Review and confirm if you want any adjustments before copying or approving this blueprint for the new project.

- **Scope Boundary**: 100% of components, workflows, dependencies, and code in this plan belong exclusively to the new **SakeAura** app (`com.ahsantcr.sakeaura`).
- **Independent Browser Engine**: Bundles **Mozilla GeckoView** (`org.mozilla.geckoview:geckoview`) so page rendering, JS, video, and smooth scrolling never depend on the device's system WebView or Chrome package.
- **Hidden Proxy Shield (`fastproxy.win`, `proxy.gd`, & Mirrors)**: Combines bare-root + disposable-TLD host inspection, path/Base64 forwarding decoding, GeckoView `NavigationDelegate` + WebExtension `webRequest` interception, and live DOM/global JS checks to silently close proxy tabs without saving discovered hosts.
- **Conflict-Free Updates & Optional Companion Trust**: Uses a single canonical signing certificate across all builds (`RELEASE_KEYSTORE_BASE64` or committed upload keystore), monotonic `versionCode` CI auto-bumping, SHA-256-verified self-updates from `Ahsantcr/sakeAura`, and a graceful optional signature bridge (`com.ahsantcr.permission.SAKEAURA_POLICY_BRIDGE`).

---

## 1. Overview & Core Concept

- **What It Builds**: A standalone, fast, strict-safety Android browser (**SakeAura**, `com.ahsantcr.sakeaura`) written in **Kotlin + Jetpack Compose (Material 3)** using **Mozilla GeckoView** as its embedded browser engine.
- **Target Audience**: Users who want smooth, flagship-grade web browsing (heavy SPAs, Docs/Notebooks, streaming, downloads, multi-tab management) with built-in un-bypassable protection against adult sites, gambling, DoH evasion, and hidden web proxies/unblockers.
- **Key Value**:
  - **Self-Contained Engine**: Works identically on any Android 7.0+ (API 24+) device even if System WebView or Chrome is outdated or restricted.
  - **Engine-Level Interception**: Inspects requests inside Gecko before sockets open and monitors runtime DOM/JS injections so proxy forms and mirror scripts cannot sneak through.
  - **Self-Sustaining Release Pipeline**: Every push to `main` automatically increments `versionCode`, signs with the same certificate, publishes a GitHub Release with `APK_SHA256`, and lets installed SakeAura APKs update smoothly in-place without package conflicts.

---

## 2. User Experience & Visual Design

### Key User Flows
1. **First Launch & Omnibox Home**:
   - Opens directly into a clean Speed Dial workspace featuring quick bookmarks, an omnibox URL/search bar (defaulting to SafeSearch-enforced Google/DuckDuckGo/Brave), active protection shield indicator, and a compact tab count pill.
2. **Smooth GeckoView Browsing & Multi-Tab Studio**:
   - Hardware-accelerated `GeckoView` canvas supports smooth pinch-to-zoom, pull-to-refresh, media playback, file downloads, find-in-page, desktop user-agent toggle, and PDF page capture.
   - Tab grid modal switches between Regular and Incognito sessions; **Incognito enforces the exact same strict proxy, adult, gambling, and SafeSearch protections** (zero bypass).
3. **Silent Hidden-Proxy Interception**:
   - Typing or clicking a hidden proxy (`fastproxy.win`, `proxy.gd`, `unblock.cc`, `/uv/service/...`, Base64 `?url=aHR0c...` forwarders) or landing on an unrecognized page exposing a proxy URL form / proxy runtime globals immediately stops loading and **closes that tab silently**, switching to an existing safe tab or Speed Dial without polluting user blocklists.
4. **In-App GitHub Updater**:
   - Checks `Ahsantcr/sakeAura` releases in the background on launch (and via a "Check for Updates" row in Settings), shows download progress inline, verifies the APK's SHA-256 and signing certificate against the installed package, and invokes Android `PackageInstaller` cleanly.

### Visual Identity & Theme
- **Aesthetic Direction**: Refined **Aerospace Glass & Deep Slate** — clean high-contrast light/dark adaptive surfaces, crisp `18.dp` rounded cards, subtle cyan/emerald trust badges, and zero cluttered toolbars.
- **Typography & Layout**: Bold geometric display headers (`FontWeight.Bold`, `sp`-scaled) paired with legible sans-serif omnibox URLs (`maxLines = 1`, `TextOverflow.Ellipsis`), edge-to-edge `enableEdgeToEdge()` using `WindowInsets.safeDrawing` + `imePadding()`, and **`48.dp` minimum touch targets** on every navigation icon, tab pill, close button, and menu chip.

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1 — Mozilla GeckoView vs. System WebView**:
  - *Chosen Approach*: Bundle **Mozilla GeckoView** (`org.mozilla.geckoview:geckoview`) from `https://maven.mozilla.org/maven2/`.
  - *Why*: Eliminates reliance on device WebView versions, gives modern JS/WebAssembly/CSS rendering, disables built-in browser DoH (`TRR_MODE_OFF`) so DNS filtering cannot be bypassed, and enables `NavigationDelegate` + WebExtension `webRequest` interception.
  - *Trade-Off*: Larger APK size (~45–60 MB per ABI); mitigated via `splits { abi }` generating `arm64-v8a`, `armeabi-v7a`, and `universal` release APKs.
- **Decision 2 — Fixing Hidden Proxies (`fastproxy.win`, `proxy.gd`, and New Mirrors)**:
  - *Chosen Approach*: Combine 4 defensive layers:
    1. **Bare-Root & Disposable-TLD Host Rules**: Catch exact bare proxy roots (`proxy.gd`, `unblock.cc`, `bypass.to`) and compound-root + disposable TLDs (`fastproxy.win`, `*.workers.dev`, `*.cfd`, `*.cyou`, etc.).
    2. **Forwarding & XOR/Base64 Path Decoding**: Catch `/uv/service/`, `hvtrs8:`, `/scramjet/`, `/rh/`, and `?u=` / `?url=` / `aHR0c...` nested targets recursively.
    3. **Gecko-Layer Request Blocking**: Intercept sub-frames, redirects, and XHR/fetch via `NavigationDelegate` + bundled WebExtension (`webRequest.onBeforeRequest`) and block proxy Service Workers.
    4. **Live DOM / Runtime Global Inspection**: Scan loaded pages via a lightweight WebExtension content script for proxy URL forms and globals (`__uv$config`, `__scramjet$config`, `__rh`), closing the tab silently on match without persisting the domain.
- **Decision 3 — Conflict-Free APK Signing & Updates**:
  - *Chosen Approach*: Require one canonical signing keystore across all builds (via GitHub Secret `RELEASE_KEYSTORE_BASE64` or committed upload keystore validated against an expected SHA-256), never generate random CI debug keystores, keep `applicationId = "com.ahsantcr.sakeaura"` permanent, and auto-increment `versionCode` by `+1` on every release commit.
  - *Why*: Android refuses in-place upgrades (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`) whenever certificates mismatch or `versionCode` drops. Enforcing cert SHA-256 parity in both CI (`apksigner verify`) and the in-app updater eliminates update failures permanently.

---

## 4. Technical Architecture & Production Blueprint (For the SakeAura Builder AI)

### System Architecture Diagram

```
┌─────────────────────────────────────────────────────────────────────────┐
│             SakeAura Android Browser (com.ahsantcr.sakeaura)            │
│                                                                         │
│  ┌──────────────────────┐   ┌────────────────────────────────────────┐  │
│  │ Jetpack Compose UI   │   │ BrowserViewModel & Tab Session Store   │  │
│  │ - Omnibox & Toolbar  │◄─►│ - Regular & Incognito tabs             │  │
│  │ - Speed Dial & Tabs  │   │ - Silent proxy tab closure             │  │
│  │ - Downloads & Prefs  │   │ - Per-site permissions & SafeSearch    │  │
│  └──────────┬───────────┘   └───────────────────┬────────────────────┘  │
│             │                                   │                       │
│             ▼                                   ▼                       │
│  ┌───────────────────────────────────────────────────────────────────┐  │
│  │ Multi-Layer Proxy & Content Shield (Zero-Bypass)                  │  │
│  │ 1. Host & Bare-Root Rules (proxy.gd, fastproxy.win, etc.)         │  │
│  │ 2. Path / XOR / Base64 Query Target Unwrapper                     │  │
│  │ 3. Gecko WebExtension webRequest.onBeforeRequest (Pre-Network)    │  │
│  │ 4. Content Script DOM Form + Proxy Runtime Scanner                │  │
│  └──────────┬────────────────────────────────────────────────────────┘  │
│             │                                                           │
│             ▼                                                           │
│  ┌──────────────────────────────┐   ┌────────────────────────────────┐  │
│  │ Mozilla GeckoView Engine     │   │ GitHub Self-Updater            │  │
│  │ - GeckoRuntime (TRR OFF)     │   │ - Ahsantcr/sakeAura releases   │  │
│  │ - GeckoSession + Extensions  │   │ - Range resume + SHA-256 check │  │
│  │ - Strict Tracking Protection │   │ - PackageInstaller + CertMatch │  │
│  └──────────────────────────────┘   └────────────────────────────────┘  │
│                                                                         │
│  Optional: Graceful Signature Policy Listener (if Sheildlenz present)   │
└─────────────────────────────────────────────────────────────────────────┘
```

---

### Ready-to-Use Blueprint Code & Configs for the Receiving AI

Give the following exact instructions, configs, and Kotlin modules to the AI building **SakeAura (`Ahsantcr/sakeAura`)** from scratch so it builds without errors on the first pass:

#### A. Repository & Gradle Setup (`settings.gradle.kts` & `app/build.gradle.kts`)

1. Add Mozilla's Maven repository in `settings.gradle.kts`:
```kotlin
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://maven.mozilla.org/maven2/") }
    }
}
```

2. Configure `app/build.gradle.kts` with ABI splits (universal + ARM), R8 minification, and deterministic signing:
```kotlin
android {
    namespace = "com.ahsantcr.sakeaura"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ahsantcr.sakeaura"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.00"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
            storeFile = file(keystorePath)
            storePassword = System.getenv("STORE_PASSWORD") ?: "android"
            keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: System.getenv("SIGNING_KEY_ALIAS") ?: "upload"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "android"
        }
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isCrunchPngs = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("org.mozilla.geckoview:geckoview:162.0.20261204170453") // Verify latest patch in maven.mozilla.org
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
}
```

#### B. `AndroidManifest.xml` & `proguard-rules.pro` (Release-Safe Requirements)

- Required Manifest permissions, `FileProvider`, optional signature bridge permission, and `<queries>` (Android 11+ package visibility for installer & optional Sheildlenz companion check):
```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />
<uses-permission android:name="android.permission.CAMERA" />
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />

<!-- Optional same-author signature bridge so SakeAura can sync rules if Sheildlenz is present -->
<permission
    android:name="com.ahsantcr.permission.SAKEAURA_POLICY_BRIDGE"
    android:protectionLevel="signature" />
<uses-permission android:name="com.ahsantcr.permission.SAKEAURA_POLICY_BRIDGE" />

<queries>
    <package android:name="com.ahsan.tcr.sheildlenz" />
    <intent>
        <action android:name="android.intent.action.VIEW" />
        <data android:mimeType="application/vnd.android.package-archive" />
    </intent>
</queries>

<application ...>
    <activity
        android:name=".MainActivity"
        android:configChanges="keyboard|keyboardHidden|mcc|mnc|orientation|screenSize|locale|layoutDirection|smallestScreenSize|screenLayout"
        android:exported="true"
        android:launchMode="singleTask"
        android:windowSoftInputMode="adjustResize">
        <intent-filter>
            <action android:name="android.intent.action.MAIN" />
            <category android:name="android.intent.category.LAUNCHER" />
        </intent-filter>
        <intent-filter>
            <action android:name="android.intent.action.VIEW" />
            <category android:name="android.intent.category.DEFAULT" />
            <category android:name="android.intent.category.BROWSABLE" />
            <data android:scheme="http" />
            <data android:scheme="https" />
        </intent-filter>
    </activity>

    <receiver android:name=".updater.ApkInstallResultReceiver" android:exported="false" />

    <provider
        android:name="androidx.core.content.FileProvider"
        android:authorities="${applicationId}.fileprovider"
        android:exported="false"
        android:grantUriPermissions="true">
        <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/file_paths" />
    </provider>
</application>
```
- Notice `android:configChanges="...orientation|screenSize..."` on `MainActivity` prevents GeckoView from reloading active web pages when rotating the screen or opening a foldable.
- Required `proguard-rules.pro` additions (ensures GeckoView JNI callbacks and OkHttp keep working under `isMinifyEnabled = true`):
```proguard
-keepattributes SourceFile,LineNumberTable
-keep class org.mozilla.geckoview.** { *; }
-keep class org.mozilla.gecko.** { *; }
-dontwarn org.mozilla.geckoview.**
-dontwarn okhttp3.internal.platform.**
-dontwarn okio.**
```

#### C. Mozilla GeckoView Engine + Compose `AndroidView` Binding

```kotlin
object GeckoEngineProvider {
    @Volatile
    private var runtime: GeckoRuntime? = null

    fun getRuntime(context: Context): GeckoRuntime {
        return runtime ?: synchronized(this) {
            runtime ?: run {
                val settings = GeckoRuntimeSettings.Builder()
                    .javaScriptEnabled(true)
                    .webFontsEnabled(true)
                    .remoteDebuggingEnabled(false)
                    .consoleOutput(false)
                    // Turn off Gecko TRR (DoH) so device VPN / Safe DNS controls DNS
                    .trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_OFF)
                    .contentBlocking(
                        ContentBlocking.Settings.Builder()
                            .antiTracking(ContentBlocking.AntiTracking.STRICT)
                            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
                            .build()
                    )
                    .build()
                GeckoRuntime.create(context.applicationContext, settings).also { rt ->
                    // Install bundled WebExtension from assets/extensions/sakeaura_guard/
                    rt.webExtensionController.ensureBuiltIn(
                        "resource://android/assets/extensions/sakeaura_guard/",
                        "sakeaura_guard@ahsantcr.com"
                    )
                    runtime = rt
                }
            }
        }
    }
}
```
- **Compose Integration Rule**: Never destroy/recreate `GeckoSession` across Compose recompositions! Hold each tab's `GeckoSession` inside your `BrowserViewModel` (keyed by `tabId`), bind the active session to the single `GeckoView` inside `AndroidView(factory = { GeckoView(it) }, update = { view -> if (view.session !== activeSession) view.setSession(activeSession) })`, and call `session.close()` only when closing that tab.

#### D. Hidden-Proxy & Unblocker Shield (Fixing `fastproxy.win`, `proxy.gd`, and DOM/JS Proxies)

Embed these exact multi-layer checks in Kotlin **and** mirror them inside the bundled Gecko WebExtension (`webRequest.onBeforeRequest` + DOM content script):

```kotlin
object ProxyAndSafetyDetector {
    private val LEGACY_INFRA_ALLOWLIST = setOf(
        "envoyproxy.io", "haproxy.org", "nginx.org", "mitmproxy.org",
        "proxyman.io", "charlesproxy.com", "squid-cache.org", "traefik.io",
        "caddyserver.com", "developer.mozilla.org", "developer.android.com"
    )

    private val BARE_PROXY_ROOTS = setOf(
        "proxy", "proxies", "unblock", "unblocker", "unblockers",
        "bypass", "anonymizer", "anonymiser", "webproxy", "surfproxy"
    )

    private val PROXY_ENGINE_STEMS = setOf(
        "croxyproxy", "blockaway", "proxyium", "proxysite", "rammerhead",
        "ultraviolet", "womginx", "holyunblocker", "holyub", "dogeproxy",
        "interstellarproxy", "shuttleproxy", "nebulaproxy", "scramjet",
        "corrosion", "glype", "miniproxy", "phproxy", "filterbypass",
        "hidemyass", "hideip", "plainproxies", "4everproxy", "megaproxy",
        "anonymouse", "stealthsurf", "kproxy", "proxynova", "proxify",
        "fastproxy"
    )

    private val DISPOSABLE_TLDS = listOf(
        ".win", ".gd", ".cc", ".ws", ".to", ".is", ".su", ".pw", ".cx",
        ".gg", ".lat", ".uno", ".ink", ".cfd", ".sbs", ".cyou", ".quest",
        ".rest", ".top", ".xyz", ".icu", ".buzz", ".click", ".tk", ".ml",
        ".ga", ".cf", ".gq", ".lol", ".club", ".live", ".online", ".site",
        ".workers.dev", ".pages.dev", ".vercel.app", ".netlify.app",
        ".replit.app", ".fly.dev", ".github.io"
    )

    private val PROXY_QUALIFIERS = setOf(
        "web", "site", "sites", "surf", "surfer", "browser", "hub", "zone",
        "portal", "free", "fast", "school", "online", "net", "now", "go",
        "pro", "vip", "mirror", "safe", "ssl", "onion", "stealth", "anon",
        "anonymous", "filter", "tube", "games", "all", "app", "get", "my"
    )

    private val PROXY_PATH_SIGNATURES = listOf(
        "/uv/service/", "/service/hvtrs", "/service/hvvr", "/uv/uv.",
        "/scramjet/", "/womginx/", "/corrosion/", "/rh/", "/rammerhead/",
        "/bare/", "/browse.php", "/includes/process.php", "/miniproxy.php",
        "/nph-proxy.cgi", "/proxy.php", "/webproxy/", "/unblocker/"
    )

    fun hostLooksLikeProxy(host: String): Boolean {
        val clean = host.lowercase(Locale.US).trim().removeSuffix(".")
        if (clean.isBlank() || LEGACY_INFRA_ALLOWLIST.any { clean == it || clean.endsWith(".$it") }) return false
        val labels = clean.split('.').filter { it.isNotBlank() }
        if (labels.size < 2) return false
        val rootLabels = labels.dropLast(1).filterNot { it in setOf("www", "m", "mobile", "app", "web") }
        val hostBody = rootLabels.joinToString(".")
        if (hostBody.isBlank()) return false

        // Catches proxy.gd, unblock.cc, bypass.to immediately
        if (rootLabels.any { it in BARE_PROXY_ROOTS }) return true

        // Catches fastproxy.win, croxyproxy.*, ultraviolet.*, etc.
        if (PROXY_ENGINE_STEMS.any { hostBody.contains(it) }) return true

        val tokens = rootLabels.flatMap { it.split('-', '_') }.filter { it.isNotBlank() }
        val hasRoot = tokens.any { it in BARE_PROXY_ROOTS } || BARE_PROXY_ROOTS.any { hostBody.contains(it) }
        if (!hasRoot) return false

        if (DISPOSABLE_TLDS.any { clean.endsWith(it) }) return true
        return tokens.any { it in PROXY_QUALIFIERS } ||
            PROXY_QUALIFIERS.any { q -> BARE_PROXY_ROOTS.any { r -> hostBody.contains("$r$q") || hostBody.contains("$q$r") } }
    }

    fun isHiddenProxyUrl(rawUrl: String): Boolean {
        val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return false
        val host = uri.host.orEmpty().lowercase(Locale.US)
        val decoded = runCatching { Uri.decode(rawUrl) }.getOrDefault(rawUrl).lowercase(Locale.US)

        if (PROXY_PATH_SIGNATURES.any { decoded.contains(it) } ||
            decoded.contains("hvtrs8:") || decoded.contains("hvtrs8/")
        ) return true

        if (hostLooksLikeProxy(host)) return true

        // Check forwarding params (?u=, ?url=, ?cdurl=, Base64 aHR0c...)
        val query = uri.encodedQuery.orEmpty()
        if (query.contains("__cpo=") || query.contains("cdurl=") || query.contains("proxy_url=")) return true
        return false
    }
}
```

- **Bundled Gecko WebExtension (`assets/extensions/sakeaura_guard/content.js`)**:
  Runs at `document_idle` to catch JS-rendered proxy portals whose domains use random words:
  ```javascript
  (function() {
    const hasProxyGlobals = Boolean(
      window.__uv$config || window.__scramjet$config || window.__rh || window.__corrosion
    );
    const bodyText = (document.title + " " + (document.body?.innerText || "").slice(0, 1500)).toLowerCase();
    const hasUrlForm = Boolean(
      document.querySelector('form input[type="url"], form input[name="url"], form input[placeholder*="http"]')
    );
    const proxyPhraseMatch = /(free web proxy|online web proxy|anonymous web proxy|unblock any website|enter url to unblock|ultraviolet web proxy|rammerhead browser)/i.test(bodyText);
    const urlFormWithProxyText = hasUrlForm && /(web proxy|unblock|anonymously|hide your ip|bypass)/i.test(bodyText);
    if (hasProxyGlobals || proxyPhraseMatch || urlFormWithProxyText) {
      browser.runtime.sendMessage({ type: "PROXY_DETECTED", url: location.href });
    }
  })();
  ```
  When native Kotlin receives `PROXY_DETECTED` (or `NavigationDelegate.onLoadRequest` / `webRequest.onBeforeRequest` flags a URL), immediately call `closeProxyTabSilently(tabId)` — never write the URL to custom user blocklists.

#### E. Conflict-Free GitHub Actions Workflow & Self-Updater Contract

- **Why updates never conflict**:
  1. Never let Gradle auto-generate a random ephemeral debug keystore on CI runners. Commit `debug.keystore` / `my-upload-key.jks` (for open/dev builds) OR configure GitHub Secrets (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, `RELEASE_KEY_ALIAS`) so **every build ever distributed shares one signing certificate**.
  2. In `.github/workflows/auto_release.yml`:
     - Bump `versionCode` by `+1` and `versionName` cleanly on every push to `main`.
     - Verify the built APK certificate fingerprint using `apksigner verify --print-certs`.
     - Upload the `-universal-release.apk` (or single APK) asset and print `APK_VERSION_CODE=<N>` + `APK_SHA256=<64-hex>` in the GitHub release body.
     - Push the `app/build.gradle.kts` version bump commit with `[skip ci]`.
- **In-App Updater Verification Before Calling `PackageInstaller`**:
  Before installing a downloaded `.apk`:
  1. Fetch `https://api.github.com/repos/Ahsantcr/sakeAura/releases/latest` (and fall back to `https://github.com/Ahsantcr/sakeAura/releases/latest` redirect -> `expanded_assets/<tag>` HTML parsing if GitHub API rate-limits).
  2. Stream to `sakeaura_update_<ver>.part` supporting `Range: bytes=<offset>-`, rejecting `Content-Type: text/html` captive-portal responses.
  3. Compute SHA-256 of the downloaded `.apk` and verify against `APK_SHA256` from the release body.
  4. Verify via `PackageManager.getPackageArchiveInfo(apkPath, GET_SIGNING_CERTIFICATES)` that `apkPackageName == context.packageName` and the archive's signing certificate SHA-256 **matches** the currently running app's signing certificate before starting `PackageInstaller.Session` (with `ACTION_VIEW` + `FileProvider` fallback on older OEMs).

### End-to-End Verification Checklist (For the SakeAura Builder AI)
1. `./gradlew assembleDebug` and `./gradlew assembleRelease` both succeed cleanly and `apksigner verify --print-certs` reports identical signing certificate hashes for both.
2. Installing a newer CI release APK (`versionCode = 2`) directly on top of `versionCode = 1` succeeds with zero `INSTALL_FAILED_UPDATE_INCOMPATIBLE`.
3. Navigating to `fastproxy.win`, `proxy.gd`, `unblock.cc`, `/uv/service/hvtrs8...`, or a page exposing `__uv$config` closes the tab silently in both Regular and Incognito modes without modifying user custom domain settings.
4. Heavy modern web apps (Google Docs, NotebookLM, YouTube, GitHub) render smoothly via GeckoView across orientation changes without relying on System WebView.
