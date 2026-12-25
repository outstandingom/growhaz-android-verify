package com.growhaz.verify.armor

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe singleton holding Mobile Armor VPN state, real-time outgoing DNS traffic logs,
 * built-in threat intelligence rules, and persisted user domain blocklist.
 */
object ArmorStore {
    private const val PREFS = "growhaz_mobile_armor_prefs"
    private const val KEY_BLOCKED = "custom_blocked_domains"
    private const val KEY_BLOCK_TRACKERS = "block_trackers"
    private const val MAX_LOGS = 150

    private val idGen = AtomicLong(1L)
    private var prefs: SharedPreferences? = null

    private val _vpnRunning = MutableStateFlow(false)
    val vpnRunning: StateFlow<Boolean> = _vpnRunning.asStateFlow()

    private val _blockTrackers = MutableStateFlow(true)
    val blockTrackers: StateFlow<Boolean> = _blockTrackers.asStateFlow()

    private val _blockedDomains = MutableStateFlow<Set<String>>(emptySet())
    val blockedDomains: StateFlow<Set<String>> = _blockedDomains.asStateFlow()

    private val _trafficLogs = MutableStateFlow<List<DnsTrafficEvent>>(emptyList())
    val trafficLogs: StateFlow<List<DnsTrafficEvent>> = _trafficLogs.asStateFlow()

    private val _totalQueries = MutableStateFlow(0)
    val totalQueries: StateFlow<Int> = _totalQueries.asStateFlow()

    private val _blockedCount = MutableStateFlow(0)
    val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()

    private val PHISHING_KEYWORDS = listOf(
        "kyc-update", "sbi-verify", "paytm-kyc", "hdfc-kyc", "icici-verify",
        "phonepe-reward", "gpay-cashback", "free-recharge", "wallet-claim",
        "apk-mod", "crack-download", "mod-apk", "login-verify", "aadhaar-update",
        "pan-verify", "lottery-winner", "claim-prize", "airdrop-claim",
    )

    private val HIGH_RISK_TLDS = setOf(
        "tk", "ml", "ga", "cf", "gq", "zip", "mov", "top", "xyz", "click", "buzz", "loan",
    )

    private val BRAND_OR_APK_KEYWORDS = listOf(
        "sbi", "hdfc", "icici", "paytm", "phonepe", "gpay", "upi", "bank",
        "aadhaar", "uidai", "pan", "kyc", "otp", "apk", "download", "wallet",
        "crypto", "login", "verify", "secure", "update",
    )

    private val TRACKER_DOMAINS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "app-measurement.com",
        "analytics.facebook.com",
        "graph.facebook.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "telemetry.sdk.inmobi.com",
        "ads.inmobi.com",
        "events.adjust.com",
        "app.adjust.com",
        "api2.branch.io",
        "logs.ironsrc.mobi",
        "unityads.unity3d.com",
        "analytics.amplitude.com",
        "api.mixpanel.com",
        "sdk.mopub.com",
        "pagead2.googlesyndication.com",
    )

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _blockTrackers.value = p.getBoolean(KEY_BLOCK_TRACKERS, true)
        _blockedDomains.value = p.getStringSet(KEY_BLOCKED, emptySet())
            ?.map { normalizeDomain(it) }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
    }

    fun setVpnRunning(running: Boolean) {
        _vpnRunning.value = running
    }

    fun setBlockTrackers(enabled: Boolean) {
        _blockTrackers.value = enabled
        prefs?.edit()?.putBoolean(KEY_BLOCK_TRACKERS, enabled)?.apply()
    }

    fun normalizeDomain(input: String): String =
        input.trim()
            .lowercase(Locale.ROOT)
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore(":")
            .trimEnd('.')

    fun toggleBlockDomain(domain: String) {
        val clean = normalizeDomain(domain)
        if (clean.isBlank()) return
        val current = _blockedDomains.value
        val updated = if (clean in current) current - clean else current + clean
        _blockedDomains.value = updated
        prefs?.edit()?.putStringSet(KEY_BLOCKED, updated)?.apply()
    }

    fun addBlockedDomain(domain: String) {
        val clean = normalizeDomain(domain)
        if (clean.isBlank()) return
        val updated = _blockedDomains.value + clean
        _blockedDomains.value = updated
        prefs?.edit()?.putStringSet(KEY_BLOCKED, updated)?.apply()
    }

    fun clearLogs() {
        _trafficLogs.value = emptyList()
        _totalQueries.value = 0
        _blockedCount.value = 0
    }

    /**
     * Evaluates an outgoing DNS domain against user blocklist, phishing signatures,
     * high-risk TLD + brand/APK combos, and optional tracker blocklist.
     * Returns Pair(shouldBlock, categoryAndReason).
     */
    fun evaluateDomain(rawDomain: String): Triple<Boolean, String, String> {
        val domain = normalizeDomain(rawDomain)
        if (domain.isBlank()) return Triple(false, "Normal", "Allowed")

        // 1) User custom blocklist (exact or subdomain match)
        val userList = _blockedDomains.value
        if (userList.any { domain == it || domain.endsWith(".$it") }) {
            return Triple(true, "Custom Block", "Blocked by your rule")
        }

        // 2) Built-in phishing / malware patterns
        if (PHISHING_KEYWORDS.any { it in domain }) {
            return Triple(true, "Phishing", "Matches known scam/malware pattern")
        }

        // 3) High-risk abuse TLD combined with banking/UPI/APK keyword
        val tld = domain.substringAfterLast(".", "")
        if (tld in HIGH_RISK_TLDS && BRAND_OR_APK_KEYWORDS.any { it in domain }) {
            return Triple(true, "Suspicious TLD", "High-risk .$tld domain with sensitive keyword")
        }

        // 4) Punycode homograph spoofing attempt
        if ("xn--" in domain) {
            return Triple(true, "Homograph", "Punycode lookalike domain detected")
        }

        // 5) Optional tracker & ad telemetry blocking
        if (_blockTrackers.value && TRACKER_DOMAINS.any { domain == it || domain.endsWith(".$it") }) {
            return Triple(true, "Tracker", "Telemetry / ad tracker blocked")
        }

        // Non-blocked classification
        val cat = when {
            TRACKER_DOMAINS.any { domain == it || domain.endsWith(".$it") } -> "Tracker"
            listOf("supabase", "growhaz", "googleapis", "gstatic", "android").any { it in domain } -> "System/API"
            listOf("whatsapp", "meta", "facebook", "instagram", "telegram").any { it in domain } -> "Messaging"
            else -> "Outgoing"
        }
        return Triple(false, cat, "Allowed")
    }

    fun recordEvent(domain: String, blocked: Boolean, category: String, reason: String) {
        val clean = normalizeDomain(domain)
        if (clean.isBlank()) return
        val event = DnsTrafficEvent(
            id = idGen.getAndIncrement(),
            domain = clean,
            timestampMs = System.currentTimeMillis(),
            blocked = blocked,
            category = category,
            reason = reason,
        )
        _totalQueries.value += 1
        if (blocked) _blockedCount.value += 1
        val current = _trafficLogs.value
        _trafficLogs.value = (listOf(event) + current).take(MAX_LOGS)
    }
}
