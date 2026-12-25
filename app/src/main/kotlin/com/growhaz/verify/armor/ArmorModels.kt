package com.growhaz.verify.armor

data class DnsTrafficEvent(
    val id: Long,
    val domain: String,
    val timestampMs: Long,
    val blocked: Boolean,
    val category: String,
    val reason: String,
    val queryType: String = "A",
    val dataTransferred: String = "",
)

data class LinkScanResult(
    val inputUrl: String,
    val finalUrl: String,
    val redirectChain: List<String>,
    val riskScore: Int,
    val verdict: String, // SAFE | SUSPICIOUS | DANGEROUS
    val findings: List<String>,
    val scannedAtMs: Long = System.currentTimeMillis(),
)

data class PermissionExposure(
    val permission: String,
    val label: String,
    val granted: Boolean,
    val weight: Int,
    val whyRisky: String,
    val dataSentToServers: String,
    val canRevokeInSettings: Boolean = true,
)

data class TrackerSdkInfo(
    val name: String,
    val serverDomains: List<String>,
    val dataCollected: String,
)

data class AppRiskInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val installSource: String,
    val isSideloaded: Boolean,
    val riskScore: Int,
    val riskLevel: String, // HIGH | MEDIUM | SAFE
    val riskTags: List<String>,
    val hasInternet: Boolean = true,
    val whyHarmfulSummary: String = "",
    val permissions: List<PermissionExposure> = emptyList(),
    val trackers: List<TrackerSdkInfo> = emptyList(),
    val fixSteps: List<String> = emptyList(),
)

data class AppAuditSummary(
    val totalScanned: Int,
    val highRiskCount: Int,
    val mediumRiskCount: Int,
    val sideloadedCount: Int,
    val apps: List<AppRiskInfo>,
    val scannedAtMs: Long = System.currentTimeMillis(),
)

data class RemoteAccessFinding(
    val id: String,
    val severity: String, // CRITICAL | HIGH | MEDIUM
    val vector: String,   // SCREEN_MIRROR | ACCESSIBILITY | NOTIFICATION_SPY | DEVICE_ADMIN | REMOTE_APP | SMS_FORWARDER | ADB_DEBUG | PROXY | KEYBOARD
    val title: String,
    val detail: String,
    val traceTarget: String,
    val packageName: String?,
    val actionType: String, // ACCESSIBILITY | NOTIFICATIONS | ADMIN | DEV_OPTIONS | APP_SETTINGS | UNINSTALL | CAST
)

data class RemoteAccessReport(
    val overallStatus: String, // CLEAR | WARNING | CRITICAL
    val criticalCount: Int,
    val highCount: Int,
    val mediumCount: Int,
    val findings: List<RemoteAccessFinding>,
    val passedChecks: List<String>,
    val scannedAtMs: Long = System.currentTimeMillis(),
)

