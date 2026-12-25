package com.growhaz.verify.armor

data class DnsTrafficEvent(
    val id: Long,
    val domain: String,
    val timestampMs: Long,
    val blocked: Boolean,
    val category: String,
    val reason: String,
)

data class LinkScanResult(
    val inputUrl: String,
    val finalUrl: String,
    val redirectChain: List<String>,
    val riskScore: Int,
    val verdict: String, // SAFE | SUSPICIOUS | DANGEROUS
    val findings: List<String>,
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
)

data class AppAuditSummary(
    val totalScanned: Int,
    val highRiskCount: Int,
    val mediumRiskCount: Int,
    val sideloadedCount: Int,
    val apps: List<AppRiskInfo>,
)
