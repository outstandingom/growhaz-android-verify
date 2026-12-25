package com.growhaz.verify.armor

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Antivirus-style Installed App, Permission Exposure & Embedded Tracker SDK Auditor.
 * - Uses per-package queries (avoids TransactionTooLargeException on devices with many apps).
 * - Checks actual GRANTED/ACTIVE permission state (including AppOps for Overlay & Install APKs)
 *   so turning off a permission in Android Settings immediately lowers the app's risk score.
 * - Explains WHY each app is flagged, WHAT data can be sent to external servers, and WHICH
 *   embedded ad/analytics tracker SDKs live inside the app.
 */
object AppArmorScanner {

    private val TRUSTED_INSTALLERS = setOf(
        "com.android.vending", // Google Play Store
        "com.sec.android.app.samsungapps", // Galaxy Store
        "com.xiaomi.mipicks", // GetApps
        "com.heytap.market", // Oppo/Realme App Market
        "com.vivo.appstore",
        "com.huawei.appmarket",
        "com.amazon.venezia",
    )

    private data class PermSpec(
        val permission: String,
        val label: String,
        val weight: Int,
        val whyRisky: String,
        val dataSentToServers: String,
    )

    private val PERM_SPECS = listOf(
        PermSpec(
            permission = "android.permission.READ_SMS",
            label = "Read SMS / OTP",
            weight = 25,
            whyRisky = "Can silently read incoming bank OTPs, UPI verification codes & private texts.",
            dataSentToServers = "Bank OTPs, verification codes, sender numbers & full SMS text",
        ),
        PermSpec(
            permission = "android.permission.RECEIVE_SMS",
            label = "Receive SMS / OTP",
            weight = 25,
            whyRisky = "Intercepts SMS messages in real time the instant they arrive on your phone.",
            dataSentToServers = "Live bank OTPs, login codes & incoming SMS messages",
        ),
        PermSpec(
            permission = "android.permission.SEND_SMS",
            label = "Send SMS",
            weight = 20,
            whyRisky = "Can send paid or phishing SMS messages from your SIM without your approval.",
            dataSentToServers = "Outbound SMS to attacker numbers or premium-rate services",
        ),
        PermSpec(
            permission = "android.permission.REQUEST_INSTALL_PACKAGES",
            label = "Install Unknown APKs",
            weight = 25,
            whyRisky = "Can download and prompt installation of hidden malware/dropper apps.",
            dataSentToServers = "Fetches remote APK payloads from external servers",
        ),
        PermSpec(
            permission = "android.permission.SYSTEM_ALERT_WINDOW",
            label = "Screen Overlay",
            weight = 20,
            whyRisky = "Can draw fake login/UPI popups over banking apps to steal PINs & passwords.",
            dataSentToServers = "Captured screen overlay inputs, fake login forms & PINs",
        ),
        PermSpec(
            permission = "android.permission.READ_CALL_LOG",
            label = "Call Logs",
            weight = 20,
            whyRisky = "Reveals who you call, call timing, duration & frequent personal contacts.",
            dataSentToServers = "Incoming/outgoing phone numbers, timestamps & call durations",
        ),
        PermSpec(
            permission = "android.permission.PROCESS_OUTGOING_CALLS",
            label = "Outgoing Calls",
            weight = 20,
            whyRisky = "Can monitor, redirect, or hijack numbers you dial.",
            dataSentToServers = "Dialed phone numbers & call routing metadata",
        ),
        PermSpec(
            permission = "android.permission.RECORD_AUDIO",
            label = "Microphone",
            weight = 12,
            whyRisky = "Can record ambient sound or voice input while active.",
            dataSentToServers = "Audio clips, voice commands & background sound metadata",
        ),
        PermSpec(
            permission = "android.permission.CAMERA",
            label = "Camera",
            weight = 10,
            whyRisky = "Can capture photos or video when the app is opened.",
            dataSentToServers = "Captured images, QR scans or video frames",
        ),
        PermSpec(
            permission = "android.permission.ACCESS_FINE_LOCATION",
            label = "Precise GPS Location",
            weight = 12,
            whyRisky = "Tracks exact home, office & travel movements down to a few meters.",
            dataSentToServers = "GPS latitude/longitude coordinates, movement history & nearby area",
        ),
        PermSpec(
            permission = "android.permission.ACCESS_BACKGROUND_LOCATION",
            label = "Background Location",
            weight = 18,
            whyRisky = "Continuously tracks your location even when the app is closed.",
            dataSentToServers = "24/7 continuous GPS trail, home/work locations & travel routes",
        ),
        PermSpec(
            permission = "android.permission.READ_CONTACTS",
            label = "Contacts",
            weight = 12,
            whyRisky = "Uploads your entire phonebook — commonly abused by loan/spam apps.",
            dataSentToServers = "Names, phone numbers & emails of everyone in your contact list",
        ),
        PermSpec(
            permission = "android.permission.READ_EXTERNAL_STORAGE",
            label = "Files & Storage",
            weight = 10,
            whyRisky = "Can access downloaded PDFs, screenshots & saved documents.",
            dataSentToServers = "Saved files, downloads & document metadata",
        ),
        PermSpec(
            permission = "android.permission.READ_MEDIA_IMAGES",
            label = "Photos & Gallery",
            weight = 10,
            whyRisky = "Can read screenshots, ID card photos & personal pictures.",
            dataSentToServers = "Selected or scanned photos, screenshots & image EXIF metadata",
        ),
    )

    private data class TrackerSignature(
        val prefixes: List<String>,
        val name: String,
        val serverDomains: List<String>,
        val dataCollected: String,
    )

    private val TRACKER_SIGNATURES = listOf(
        TrackerSignature(
            listOf("com.facebook."),
            "Meta / Facebook SDK",
            listOf("graph.facebook.com", "analytics.facebook.com"),
            "App events, advertising ID, device info & social graph metadata",
        ),
        TrackerSignature(
            listOf("com.google.android.gms.ads"),
            "Google AdMob Ads",
            listOf("doubleclick.net", "googleadservices.com", "googlesyndication.com"),
            "Advertising ID, ad clicks, rough location & device model",
        ),
        TrackerSignature(
            listOf("com.google.firebase.analytics", "com.google.android.gms.measurement"),
            "Firebase Analytics",
            listOf("app-measurement.com", "google-analytics.com"),
            "Screen views, session duration, device fingerprint & app events",
        ),
        TrackerSignature(
            listOf("com.google.firebase.crashlytics"),
            "Firebase Crashlytics",
            listOf("firebase-settings.crashlytics.com"),
            "Crash logs, device hardware state & OS version",
        ),
        TrackerSignature(
            listOf("com.appsflyer."),
            "AppsFlyer Attribution",
            listOf("appsflyer.com"),
            "Install source, ad campaign clicks, device ID & in-app actions",
        ),
        TrackerSignature(
            listOf("com.adjust.sdk"),
            "Adjust Tracker",
            listOf("app.adjust.com", "events.adjust.com"),
            "Advertising ID, install attribution & behavioral events",
        ),
        TrackerSignature(
            listOf("io.branch."),
            "Branch.io Attribution",
            listOf("api2.branch.io"),
            "Deep-link clicks, device fingerprint & cross-app referral data",
        ),
        TrackerSignature(
            listOf("com.onesignal."),
            "OneSignal Messaging & Tracking",
            listOf("onesignal.com"),
            "Push token, device timezone, app opens & notification clicks",
        ),
        TrackerSignature(
            listOf("com.clevertap."),
            "CleverTap Analytics",
            listOf("clevertap-prod.com"),
            "User profile events, screen activity & engagement telemetry",
        ),
        TrackerSignature(
            listOf("com.moengage."),
            "MoEngage Analytics",
            listOf("moengage.com"),
            "Behavioral analytics, session logs & push engagement",
        ),
        TrackerSignature(
            listOf("com.inmobi."),
            "InMobi Ad Tracker",
            listOf("ads.inmobi.com", "telemetry.sdk.inmobi.com"),
            "Advertising ID, location signals & ad telemetry",
        ),
        TrackerSignature(
            listOf("com.unity3d.ads"),
            "Unity Ads",
            listOf("unityads.unity3d.com"),
            "Ad views, device specs & gaming telemetry",
        ),
        TrackerSignature(
            listOf("com.applovin."),
            "AppLovin Ads",
            listOf("applovin.com"),
            "Ad bidding telemetry, device ID & usage metrics",
        ),
        TrackerSignature(
            listOf("com.ironsource."),
            "IronSource Ads",
            listOf("logs.ironsrc.mobi"),
            "Ad mediation metrics & device identifiers",
        ),
        TrackerSignature(
            listOf("com.bytedance.sdk", "com.pangle."),
            "Pangle / ByteDance Ads",
            listOf("ads.tiktok.com", "pangle.io"),
            "Advertising ID, device metadata & ad interactions",
        ),
        TrackerSignature(
            listOf("com.mixpanel.", "com.amplitude."),
            "Mixpanel / Amplitude",
            listOf("api.mixpanel.com", "analytics.amplitude.com"),
            "Fine-grained user clicks, screen funnels & device profile",
        ),
    )

    suspend fun scanInstalledApps(
        context: Context,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): AppAuditSummary = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val userApps = runCatching { pm.getInstalledApplications(0) }
            .getOrDefault(emptyList())
            .filter { appInfo ->
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                !isSystem && appInfo.packageName != selfPkg
            }
        val total = userApps.size
        val results = mutableListOf<AppRiskInfo>()

        userApps.forEachIndexed { idx, appInfo ->
            analyzePackage(context, pm, appInfo)?.let { results.add(it) }
            if ((idx + 1) % 4 == 0 || idx + 1 == total) {
                onProgress(idx + 1, total)
            }
        }

        val sorted = results.sortedWith(
            compareByDescending<AppRiskInfo> { it.riskScore }.thenBy { it.appName.lowercase(Locale.ROOT) }
        )
        AppAuditSummary(
            totalScanned = sorted.size,
            highRiskCount = sorted.count { it.riskLevel == "HIGH" },
            mediumRiskCount = sorted.count { it.riskLevel == "MEDIUM" },
            sideloadedCount = sorted.count { it.isSideloaded },
            apps = sorted,
            scannedAtMs = System.currentTimeMillis(),
        )
    }

    suspend fun scanSingleApp(context: Context, packageName: String): AppRiskInfo? = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val appInfo = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull() ?: return@withContext null
        analyzePackage(context, pm, appInfo)
    }

    @Suppress("DEPRECATION")
    private fun analyzePackage(context: Context, pm: PackageManager, appInfo: ApplicationInfo): AppRiskInfo? {
        val pkgName = appInfo.packageName
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS
        val pkg = runCatching { pm.getPackageInfo(pkgName, flags) }
            .getOrElse {
                runCatching { pm.getPackageInfo(pkgName, PackageManager.GET_PERMISSIONS) }.getOrNull()
            } ?: return null

        val appName = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkgName)
        val installer = getInstallerPackage(pm, pkgName)
        val isSideloaded = installer == null || installer !in TRUSTED_INSTALLERS

        val requested = pkg.requestedPermissions ?: emptyArray()
        val requestedFlags = pkg.requestedPermissionsFlags
        val permIndexMap = HashMap<String, Int>(requested.size)
        requested.forEachIndexed { idx, p -> permIndexMap[p] = idx }

        val hasInternet = "android.permission.INTERNET" in permIndexMap

        val exposures = mutableListOf<PermissionExposure>()
        var score = 0
        val tags = linkedSetOf<String>()

        if (isSideloaded) {
            score += 30
            tags.add("Sideloaded APK")
        }

        var hasActiveHighRiskPerm = false
        val addedLabels = mutableSetOf<String>()
        for (spec in PERM_SPECS) {
            val idx = permIndexMap[spec.permission] ?: continue
            val granted = isPermissionGranted(context, appInfo, pkgName, spec.permission, idx, requestedFlags)
            exposures.add(
                PermissionExposure(
                    permission = spec.permission,
                    label = spec.label,
                    granted = granted,
                    weight = spec.weight,
                    whyRisky = spec.whyRisky,
                    dataSentToServers = spec.dataSentToServers,
                    canRevokeInSettings = true,
                )
            )
            if (granted) {
                if (addedLabels.add(spec.label)) {
                    score += spec.weight
                }
                tags.add(spec.label)
                if (spec.weight >= 20) hasActiveHighRiskPerm = true
            }
        }

        // Detect embedded ad/analytics tracker SDKs from manifest components
        val componentNames = buildList {
            pkg.services?.forEach { it.name?.let { n -> add(n.lowercase(Locale.ROOT)) } }
            pkg.receivers?.forEach { it.name?.let { n -> add(n.lowercase(Locale.ROOT)) } }
            pkg.providers?.forEach { it.name?.let { n -> add(n.lowercase(Locale.ROOT)) } }
        }
        val detectedTrackers = mutableListOf<TrackerSdkInfo>()
        for (sig in TRACKER_SIGNATURES) {
            if (componentNames.any { cn -> sig.prefixes.any { pref -> cn.startsWith(pref) } }) {
                detectedTrackers.add(
                    TrackerSdkInfo(
                        name = sig.name,
                        serverDomains = sig.serverDomains,
                        dataCollected = sig.dataCollected,
                    )
                )
            }
        }

        if (hasInternet && detectedTrackers.isNotEmpty()) {
            score += (detectedTrackers.size * 5).coerceAtMost(20)
            tags.add("${detectedTrackers.size} Tracker SDK${if (detectedTrackers.size > 1) "s" else ""}")
        }

        // Combo multiplier ONLY when high-risk permissions are actually ACTIVE on a sideloaded app
        if (isSideloaded && hasActiveHighRiskPerm) {
            score = maxOf(score, 75)
        }

        val capped = score.coerceIn(0, 100)
        val level = when {
            capped >= 65 -> "HIGH"
            capped >= 30 -> "MEDIUM"
            else -> "SAFE"
        }

        val activePerms = exposures.filter { it.granted }
        val revokedPerms = exposures.filter { !it.granted }

        // Clear plain-English summary of WHY harmful
        val whyHarmfulSummary = buildString {
            when {
                isSideloaded && hasActiveHighRiskPerm -> {
                    val topNames = activePerms.filter { it.weight >= 20 }.take(2).joinToString(" & ") { it.label }
                    append("Active $topNames permissions")
                    if (hasInternet) append(" + Internet access")
                    append(" let this sideloaded APK capture sensitive data and send it to external servers.")
                }
                activePerms.any { it.weight >= 20 } -> {
                    val topNames = activePerms.filter { it.weight >= 20 }.take(2).joinToString(" & ") { it.label }
                    append("Has active high-risk access ($topNames)")
                    if (hasInternet) append(" and can transmit captured data online.") else append(".")
                }
                activePerms.isNotEmpty() && detectedTrackers.isNotEmpty() && hasInternet -> {
                    append("Active ${activePerms.take(2).joinToString(", ") { it.label }} access plus ${detectedTrackers.size} ad/telemetry SDK(s) sending usage data to external servers.")
                }
                detectedTrackers.isNotEmpty() && hasInternet -> {
                    append("No active high-risk permissions, but contains ${detectedTrackers.size} ad/telemetry tracker SDK(s) sending device & usage data externally.")
                }
                isSideloaded -> {
                    append("Installed outside Google Play Store / OEM stores (manual APK). Keep sensitive permissions turned OFF.")
                }
                revokedPerms.isNotEmpty() -> {
                    append("Risky permissions are currently turned OFF. App cannot access or upload those items.")
                }
                else -> {
                    append("No active high-risk permissions or embedded tracker SDKs detected.")
                }
            }
        }

        // Actionable fix steps
        val fixSteps = mutableListOf<String>()
        activePerms.sortedByDescending { it.weight }.take(4).forEach { p ->
            fixSteps.add("Turn OFF ${p.label} in Fix Permissions -> Permissions")
        }
        if (detectedTrackers.isNotEmpty()) {
            fixSteps.add("Block tracker server domains below or turn on Mobile Armor DNS Guard")
        }
        if (isSideloaded && hasActiveHighRiskPerm) {
            fixSteps.add("If you do not trust this APK source, uninstall it immediately")
        }
        if (fixSteps.isEmpty()) {
            fixSteps.add("No urgent action required — keep reviewing permissions after updates")
        }

        return AppRiskInfo(
            packageName = pkgName,
            appName = appName,
            versionName = pkg.versionName ?: "—",
            installSource = installer ?: "Unknown / Manual APK",
            isSideloaded = isSideloaded,
            riskScore = capped,
            riskLevel = level,
            riskTags = tags.toList(),
            hasInternet = hasInternet,
            whyHarmfulSummary = whyHarmfulSummary,
            permissions = exposures.sortedWith(
                compareByDescending<PermissionExposure> { it.granted }.thenByDescending { it.weight }
            ),
            trackers = detectedTrackers,
            fixSteps = fixSteps,
        )
    }

    @Suppress("DEPRECATION")
    private fun isPermissionGranted(
        context: Context,
        appInfo: ApplicationInfo,
        packageName: String,
        permission: String,
        idx: Int,
        requestedFlags: IntArray?,
    ): Boolean {
        if (permission == "android.permission.SYSTEM_ALERT_WINDOW") {
            return runCatching {
                val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, appInfo.uid, packageName)
                } else {
                    appOps.checkOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, appInfo.uid, packageName)
                }
                mode == AppOpsManager.MODE_ALLOWED
            }.getOrDefault(false)
        }
        if (permission == "android.permission.REQUEST_INSTALL_PACKAGES") {
            return runCatching {
                val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps.unsafeCheckOpNoThrow("android:request_install_packages", appInfo.uid, packageName)
                } else {
                    appOps.checkOpNoThrow("android:request_install_packages", appInfo.uid, packageName)
                }
                mode == AppOpsManager.MODE_ALLOWED
            }.getOrDefault(false)
        }
        return requestedFlags != null &&
            idx < requestedFlags.size &&
            (requestedFlags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
    }

    @Suppress("DEPRECATION")
    private fun getInstallerPackage(pm: PackageManager, packageName: String): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                pm.getInstallerPackageName(packageName)
            }
        }.getOrNull()
    }
}
