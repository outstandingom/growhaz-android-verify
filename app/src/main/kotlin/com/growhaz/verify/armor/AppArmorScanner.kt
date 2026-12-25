package com.growhaz.verify.armor

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Antivirus-style Installed App & Permission Risk Auditor.
 * Uses Android PackageManager to detect sideloaded APKs and dangerous permission combinations
 * (e.g., Sideloaded + SMS/OTP reading, Overlay attacks, or Install-Packages dropper capability).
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

    private val PERM_WEIGHTS = listOf(
        "android.permission.READ_SMS" to (25 to "SMS/OTP Access"),
        "android.permission.RECEIVE_SMS" to (25 to "SMS/OTP Access"),
        "android.permission.SEND_SMS" to (20 to "Send SMS"),
        "android.permission.REQUEST_INSTALL_PACKAGES" to (25 to "Can Install APKs"),
        "android.permission.SYSTEM_ALERT_WINDOW" to (20 to "Screen Overlay"),
        "android.permission.READ_CALL_LOG" to (20 to "Call Logs"),
        "android.permission.PROCESS_OUTGOING_CALLS" to (20 to "Outgoing Calls"),
        "android.permission.RECORD_AUDIO" to (10 to "Microphone"),
        "android.permission.CAMERA" to (10 to "Camera"),
        "android.permission.ACCESS_FINE_LOCATION" to (10 to "Precise Location"),
        "android.permission.READ_CONTACTS" to (10 to "Contacts"),
    )

    suspend fun scanInstalledApps(context: Context): AppAuditSummary = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val packages = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        val selfPkg = context.packageName
        val results = mutableListOf<AppRiskInfo>()

        for (pkg in packages) {
            val appInfo = pkg.applicationInfo ?: continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem || pkg.packageName == selfPkg) continue

            val appName = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg.packageName)
            val installer = getInstallerPackage(pm, pkg.packageName)
            val isSideloaded = installer == null || installer !in TRUSTED_INSTALLERS

            val requested = pkg.requestedPermissions?.toSet() ?: emptySet()
            var score = 0
            val tags = linkedSetOf<String>()

            if (isSideloaded) {
                score += 30
                tags.add("Sideloaded APK")
            }

            var hasHighRiskPerm = false
            for ((perm, pair) in PERM_WEIGHTS) {
                if (perm in requested) {
                    val (weight, label) = pair
                    if (tags.add(label)) {
                        score += weight
                    }
                    if (weight >= 20) hasHighRiskPerm = true
                }
            }

            // Combo multiplier: sideloaded apps with SMS/Overlay/Install perms are classic Android trojans/droppers
            if (isSideloaded && hasHighRiskPerm) {
                score = maxOf(score, 75)
            }

            val capped = score.coerceIn(0, 100)
            val level = when {
                capped >= 65 -> "HIGH"
                capped >= 30 -> "MEDIUM"
                else -> "SAFE"
            }

            results.add(
                AppRiskInfo(
                    packageName = pkg.packageName,
                    appName = appName,
                    versionName = pkg.versionName ?: "—",
                    installSource = installer ?: "Unknown / Manual APK",
                    isSideloaded = isSideloaded,
                    riskScore = capped,
                    riskLevel = level,
                    riskTags = tags.toList(),
                )
            )
        }

        val sorted = results.sortedWith(compareByDescending<AppRiskInfo> { it.riskScore }.thenBy { it.appName.lowercase() })
        AppAuditSummary(
            totalScanned = sorted.size,
            highRiskCount = sorted.count { it.riskLevel == "HIGH" },
            mediumRiskCount = sorted.count { it.riskLevel == "MEDIUM" },
            sideloadedCount = sorted.count { it.isSideloaded },
            apps = sorted,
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
