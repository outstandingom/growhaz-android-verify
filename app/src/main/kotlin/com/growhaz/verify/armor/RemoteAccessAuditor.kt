package com.growhaz.verify.armor

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Traces active or latent remote-access and incoming-message/OTP interception vectors on Android:
 *  1. Active screen mirroring / virtual displays (DisplayManager)
 *  2. Enabled third-party Accessibility remote-control services
 *  3. Notification Listeners silently reading incoming SMS OTPs, WhatsApp & bank alerts
 *  4. Active third-party Device Administrator apps
 *  5. Installed remote-control / screen-share tools (AnyDesk, TeamViewer, RustDesk, AirDroid, etc.)
 *  6. Non-default apps with GRANTED SMS/OTP + INTERNET (potential silent OTP forwarders)
 *  7. USB / Wireless ADB debugging, active HTTP proxy, and sideloaded keyboards
 */
object RemoteAccessAuditor {

    private val TRUSTED_INSTALLERS = setOf(
        "com.android.vending",
        "com.sec.android.app.samsungapps",
        "com.xiaomi.mipicks",
        "com.heytap.market",
        "com.vivo.appstore",
        "com.huawei.appmarket",
        "com.amazon.venezia",
    )

    private val REMOTE_APP_PREFIXES = listOf(
        "com.anydesk.",
        "com.teamviewer.",
        "com.carriez.flutter_hbb", // RustDesk
        "com.sand.airdroid",
        "com.sand.airmirror",
        "com.splashtop.",
        "com.zoho.assist",
        "com.realvnc.",
        "com.google.chromeremotedesktop",
        "com.awesun.",
        "com.todesk.",
        "com.apowersoft.",
        "com.logmein.",
        "com.supremocontrol",
        "com.screenconnect",
        "com.bomgar.",
    )

    private val KNOWN_SAFE_SMS_APPS = setOf(
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.android.messaging",
        "com.samsung.android.messaging",
        "com.oneplus.mms",
        "com.miui.mms",
        "com.vivo.message",
        "com.coloros.mms",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.truecaller",
    )

    private val SPY_NAME_HINTS = listOf(
        "forward", "spy", "remote", "tracker", "monitor", "autosms", "sms2", "rat", "stalker", "keylog",
    )

    suspend fun runAudit(context: Context): RemoteAccessReport = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val cr = context.contentResolver
        val selfPkg = context.packageName
        val findings = mutableListOf<RemoteAccessFinding>()
        val passed = mutableListOf<String>()
        var idx = 1

        // 1. Active Screen Mirroring / Virtual Displays
        val secondaryDisplays = runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dm.displays.filter { it.displayId != Display.DEFAULT_DISPLAY }
        }.getOrDefault(emptyList())

        if (secondaryDisplays.isNotEmpty()) {
            secondaryDisplays.forEach { d ->
                findings.add(
                    RemoteAccessFinding(
                        id = "mirror_${idx++}",
                        severity = "CRITICAL",
                        vector = "SCREEN_MIRROR",
                        title = "Active Screen Mirroring / Virtual Display",
                        detail = "Another screen, cast, or recording session is currently mirroring your phone display in real time.",
                        traceTarget = "Display #${d.displayId}: ${d.name ?: "Virtual Display"}",
                        packageName = null,
                        actionType = "CAST",
                    )
                )
            }
        } else {
            passed.add("No active screen mirroring or hidden virtual displays")
        }

        // 2. Enabled Third-Party Accessibility Services
        val a11yFound = mutableListOf<String>()
        runCatching {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            enabled.forEach { info ->
                val svcInfo = info.resolveInfo?.serviceInfo ?: return@forEach
                val pkgName = svcInfo.packageName ?: return@forEach
                if (pkgName == selfPkg) return@forEach
                val appInfo = runCatching { pm.getApplicationInfo(pkgName, 0) }.getOrNull()
                val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isKnownRemote = REMOTE_APP_PREFIXES.any { pkgName.lowercase(Locale.ROOT).startsWith(it) }
                if (isSystem && !isKnownRemote) return@forEach

                val appName = appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: pkgName
                val caps = info.capabilities
                val capNotes = buildList {
                    if ((caps and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT) != 0) {
                        add("read every screen & OTP")
                    }
                    if ((caps and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) != 0) {
                        add("remotely tap/swipe")
                    }
                    if ((caps and AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS) != 0) {
                        add("intercept keystrokes")
                    }
                }
                val capText = if (capNotes.isNotEmpty()) capNotes.joinToString(", ") else "control UI events"
                a11yFound.add(pkgName)
                findings.add(
                    RemoteAccessFinding(
                        id = "a11y_${idx++}",
                        severity = "CRITICAL",
                        vector = "ACCESSIBILITY",
                        title = "$appName Has Accessibility Remote Control",
                        detail = "Enabled Accessibility service can $capText. Turn this OFF immediately unless you intentionally enabled it.",
                        traceTarget = "$pkgName (${svcInfo.name})",
                        packageName = pkgName,
                        actionType = "ACCESSIBILITY",
                    )
                )
            }
        }
        if (a11yFound.isEmpty()) {
            passed.add("No third-party Accessibility remote-control services active")
        }

        // 3. Notification Listeners Reading Incoming Messages & OTPs
        val notifListenersFound = mutableListOf<String>()
        runCatching {
            val raw = Settings.Secure.getString(cr, "enabled_notification_listeners").orEmpty()
            val components = raw.split(":").mapNotNull { ComponentName.unflattenFromString(it.trim()) }
            val seenPkgs = mutableSetOf<String>()
            components.forEach { cn ->
                val pkgName = cn.packageName
                if (pkgName == selfPkg || !seenPkgs.add(pkgName)) return@forEach
                val appInfo = runCatching { pm.getApplicationInfo(pkgName, 0) }.getOrNull() ?: return@forEach
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (isSystem) return@forEach

                val appName = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkgName)
                val installer = getInstallerPackage(pm, pkgName)
                val isSideloaded = installer == null || installer !in TRUSTED_INSTALLERS
                val pkgInfo = runCatching { pm.getPackageInfo(pkgName, PackageManager.GET_PERMISSIONS) }.getOrNull()
                val hasInternet = pkgInfo?.requestedPermissions?.contains("android.permission.INTERNET") == true

                notifListenersFound.add(pkgName)
                findings.add(
                    RemoteAccessFinding(
                        id = "notif_${idx++}",
                        severity = if (isSideloaded) "CRITICAL" else "HIGH",
                        vector = "NOTIFICATION_SPY",
                        title = "$appName Can Read All Incoming Messages & OTPs",
                        detail = "Granted Notification Access — can silently read incoming SMS OTPs, WhatsApp messages & bank alerts${if (hasInternet) " and send them online" else ""}.",
                        traceTarget = pkgName,
                        packageName = pkgName,
                        actionType = "NOTIFICATIONS",
                    )
                )
            }
        }
        if (notifListenersFound.isEmpty()) {
            passed.add("No third-party apps reading incoming OTP/message notifications")
        }

        // 4. Active Device Administrator Apps
        val adminFound = mutableListOf<String>()
        runCatching {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val admins = dpm.activeAdmins.orEmpty()
            admins.forEach { admin ->
                val pkgName = admin.packageName
                if (pkgName == selfPkg) return@forEach
                val appInfo = runCatching { pm.getApplicationInfo(pkgName, 0) }.getOrNull() ?: return@forEach
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (isSystem) return@forEach

                val appName = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkgName)
                adminFound.add(pkgName)
                findings.add(
                    RemoteAccessFinding(
                        id = "admin_${idx++}",
                        severity = "HIGH",
                        vector = "DEVICE_ADMIN",
                        title = "$appName Has Device Administrator Control",
                        detail = "Can remotely lock/wipe this phone, enforce policies, or block uninstallation.",
                        traceTarget = "${admin.packageName}/${admin.shortClassName}",
                        packageName = pkgName,
                        actionType = "ADMIN",
                    )
                )
            }
        }
        if (adminFound.isEmpty()) {
            passed.add("No third-party Device Administrator apps active")
        }

        // 5. Installed Remote-Control Apps & Active SMS/OTP Forwarders
        val remoteAppsFound = mutableListOf<String>()
        val smsForwardersFound = mutableListOf<String>()
        val installedApps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        for (appInfo in installedApps) {
            val pkgName = appInfo.packageName
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem || pkgName == selfPkg) continue
            val lowerPkg = pkgName.lowercase(Locale.ROOT)
            val appName = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkgName)
            val lowerName = appName.lowercase(Locale.ROOT)
            val installer = getInstallerPackage(pm, pkgName) ?: "Unknown / Manual APK"
            val isSideloaded = installer == "Unknown / Manual APK" || installer !in TRUSTED_INSTALLERS

            if (REMOTE_APP_PREFIXES.any { lowerPkg.startsWith(it) }) {
                remoteAppsFound.add(pkgName)
                findings.add(
                    RemoteAccessFinding(
                        id = "remote_app_${idx++}",
                        severity = if (isSideloaded) "CRITICAL" else "HIGH",
                        vector = "REMOTE_APP",
                        title = "Remote Control App Installed: $appName",
                        detail = "Can allow another person to view and control this phone remotely. Source: $installer.",
                        traceTarget = pkgName,
                        packageName = pkgName,
                        actionType = "UNINSTALL",
                    )
                )
            }

            if (pkgName !in KNOWN_SAFE_SMS_APPS) {
                val pkgInfo = runCatching { pm.getPackageInfo(pkgName, PackageManager.GET_PERMISSIONS) }.getOrNull()
                val req = pkgInfo?.requestedPermissions
                val reqFlags = pkgInfo?.requestedPermissionsFlags
                if (req != null && reqFlags != null) {
                    val hasInternet = req.contains("android.permission.INTERNET")
                    val hasActiveSms = req.indices.any { i ->
                        val p = req[i]
                        (p == "android.permission.READ_SMS" || p == "android.permission.RECEIVE_SMS") &&
                            i < reqFlags.size &&
                            (reqFlags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                    }
                    if (hasActiveSms && hasInternet) {
                        val suspiciousName = SPY_NAME_HINTS.any { it in lowerPkg || it in lowerName }
                        smsForwardersFound.add(pkgName)
                        findings.add(
                            RemoteAccessFinding(
                                id = "sms_fwd_${idx++}",
                                severity = if (isSideloaded || suspiciousName) "CRITICAL" else "HIGH",
                                vector = "SMS_FORWARDER",
                                title = "$appName Has Active SMS/OTP Access + Internet",
                                detail = "Can read incoming SMS/OTPs and forward them to external servers. Turn OFF SMS permission or uninstall if unexpected.",
                                traceTarget = "$pkgName ($installer)",
                                packageName = pkgName,
                                actionType = "APP_SETTINGS",
                            )
                        )
                    }
                }
            }
        }
        if (remoteAppsFound.isEmpty()) {
            passed.add("No known remote-control / screen-share apps installed")
        }
        if (smsForwardersFound.isEmpty()) {
            passed.add("No unexpected apps with active SMS/OTP + Internet access")
        }

        // 6. USB / Wireless ADB Debugging
        val adbUsb = runCatching { Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1 }.getOrDefault(false)
        val adbWifi = runCatching { Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1 }.getOrDefault(false)
        if (adbWifi) {
            findings.add(
                RemoteAccessFinding(
                    id = "adb_wifi_${idx++}",
                    severity = "CRITICAL",
                    vector = "ADB_DEBUG",
                    title = "Wireless Debugging (ADB over Wi-Fi) Active",
                    detail = "Devices on your Wi-Fi network could connect and remotely control this phone.",
                    traceTarget = "adb_wifi_enabled = 1",
                    packageName = null,
                    actionType = "DEV_OPTIONS",
                )
            )
        }
        if (adbUsb) {
            findings.add(
                RemoteAccessFinding(
                    id = "adb_usb_${idx++}",
                    severity = "MEDIUM",
                    vector = "ADB_DEBUG",
                    title = "USB Debugging (ADB) Enabled",
                    detail = "A connected computer can execute shell commands, mirror your screen, or extract app data.",
                    traceTarget = "Settings.Global.adb_enabled = 1",
                    packageName = null,
                    actionType = "DEV_OPTIONS",
                )
            )
        }
        if (!adbUsb && !adbWifi) {
            passed.add("USB & Wireless ADB debugging are OFF")
        }

        // 7. Active HTTP Proxy
        val proxyHost = runCatching { System.getProperty("http.proxyHost") }.getOrNull().orEmpty().trim()
        val proxyPort = runCatching { System.getProperty("http.proxyPort") }.getOrNull().orEmpty().trim()
        if (proxyHost.isNotBlank()) {
            findings.add(
                RemoteAccessFinding(
                    id = "proxy_${idx++}",
                    severity = "HIGH",
                    vector = "PROXY",
                    title = "Active Network Proxy Detected",
                    detail = "Your phone traffic is routed through a proxy server that can inspect or intercept requests.",
                    traceTarget = if (proxyPort.isNotBlank()) "$proxyHost:$proxyPort" else proxyHost,
                    packageName = null,
                    actionType = "APP_SETTINGS",
                )
            )
        } else {
            passed.add("No suspicious network HTTP proxy configured")
        }

        // 8. Sideloaded Active Keyboard (Keylogger Risk)
        val kbFlagged = runCatching {
            val ime = Settings.Secure.getString(cr, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
            val kbPkg = ime.substringBefore("/").trim()
            if (kbPkg.isBlank()) return@runCatching false
            val appInfo = pm.getApplicationInfo(kbPkg, 0)
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem) return@runCatching false
            val installer = getInstallerPackage(pm, kbPkg)
            val isSideloaded = installer == null || installer !in TRUSTED_INSTALLERS
            if (!isSideloaded) return@runCatching false
            val kbName = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(kbPkg)
            findings.add(
                RemoteAccessFinding(
                    id = "kb_${idx++}",
                    severity = "HIGH",
                    vector = "KEYBOARD",
                    title = "Sideloaded Keyboard Active: $kbName",
                    detail = "Third-party sideloaded keyboards can log every password, OTP & message you type.",
                    traceTarget = kbPkg,
                    packageName = kbPkg,
                    actionType = "APP_SETTINGS",
                )
            )
            true
        }.getOrDefault(false)
        if (!kbFlagged) {
            passed.add("Active keyboard is from a trusted source")
        }

        val severityRank = mapOf("CRITICAL" to 3, "HIGH" to 2, "MEDIUM" to 1)
        val sortedFindings = findings.sortedByDescending { severityRank[it.severity] ?: 0 }
        val crit = sortedFindings.count { it.severity == "CRITICAL" }
        val high = sortedFindings.count { it.severity == "HIGH" }
        val med = sortedFindings.count { it.severity == "MEDIUM" }
        val status = when {
            crit > 0 -> "CRITICAL"
            high > 0 || med > 0 -> "WARNING"
            else -> "CLEAR"
        }

        RemoteAccessReport(
            overallStatus = status,
            criticalCount = crit,
            highCount = high,
            mediumCount = med,
            findings = sortedFindings,
            passedChecks = passed,
            scannedAtMs = System.currentTimeMillis(),
        )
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
