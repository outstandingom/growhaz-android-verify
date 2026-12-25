package com.growhaz.verify.armor

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class DomainDecision(
    val blocked: Boolean,
    val category: String,
    val reason: String,
    val dataTransferred: String,
)

/**
 * Thread-safe singleton holding Mobile Armor VPN state, real-time outgoing DNS traffic logs,
 * built-in threat intelligence rules, custom block/allow override lists, and persisted
 * app audit & link scan results.
 */
object ArmorStore {
    private const val PREFS = "growhaz_mobile_armor_prefs"
    private const val KEY_BLOCKED = "custom_blocked_domains"
    private const val KEY_ALLOWED = "custom_allowed_domains"
    private const val KEY_BLOCK_TRACKERS = "block_trackers"
    private const val KEY_PROTECT_ESSENTIAL = "protect_essential_services"
    private const val KEY_BLOCK_REMOTE_RELAYS = "block_remote_relays"
    private const val KEY_REMOTE_REPORT = "saved_remote_report_json"
    private const val KEY_REMOTE_ALERTS = "saved_remote_alerts_json"
    private const val KEY_APP_AUDIT = "saved_app_audit_json"
    private const val KEY_LINK_HISTORY = "saved_link_history_json"
    private const val KEY_TRAFFIC_LOGS = "saved_traffic_logs_json"
    private const val KEY_TOTAL_QUERIES = "saved_total_queries"
    private const val KEY_BLOCKED_COUNT = "saved_blocked_count"
    private const val MAX_LOGS = 150
    private const val MAX_PERSISTED_LOGS = 80
    private const val MAX_LINK_HISTORY = 20
    private const val MAX_REMOTE_ALERTS = 40

    private val idGen = AtomicLong(1L)
    private var prefs: SharedPreferences? = null

    private val _vpnRunning = MutableStateFlow(false)
    val vpnRunning: StateFlow<Boolean> = _vpnRunning.asStateFlow()

    private val _blockTrackers = MutableStateFlow(true)
    val blockTrackers: StateFlow<Boolean> = _blockTrackers.asStateFlow()

    private val _protectEssential = MutableStateFlow(true)
    val protectEssential: StateFlow<Boolean> = _protectEssential.asStateFlow()

    private val _blockRemoteRelays = MutableStateFlow(false)
    val blockRemoteRelays: StateFlow<Boolean> = _blockRemoteRelays.asStateFlow()

    private val _remoteReport = MutableStateFlow<RemoteAccessReport?>(null)
    val remoteReport: StateFlow<RemoteAccessReport?> = _remoteReport.asStateFlow()

    private val _remoteAlerts = MutableStateFlow<List<DnsTrafficEvent>>(emptyList())
    val remoteAlerts: StateFlow<List<DnsTrafficEvent>> = _remoteAlerts.asStateFlow()

    private val _blockedDomains = MutableStateFlow<Set<String>>(emptySet())
    val blockedDomains: StateFlow<Set<String>> = _blockedDomains.asStateFlow()

    private val _allowedDomains = MutableStateFlow<Set<String>>(emptySet())
    val allowedDomains: StateFlow<Set<String>> = _allowedDomains.asStateFlow()

    private val _trafficLogs = MutableStateFlow<List<DnsTrafficEvent>>(emptyList())
    val trafficLogs: StateFlow<List<DnsTrafficEvent>> = _trafficLogs.asStateFlow()

    private val _totalQueries = MutableStateFlow(0)
    val totalQueries: StateFlow<Int> = _totalQueries.asStateFlow()

    private val _blockedCount = MutableStateFlow(0)
    val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()

    private val _appAudit = MutableStateFlow<AppAuditSummary?>(null)
    val appAudit: StateFlow<AppAuditSummary?> = _appAudit.asStateFlow()

    private val _linkHistory = MutableStateFlow<List<LinkScanResult>>(emptyList())
    val linkHistory: StateFlow<List<LinkScanResult>> = _linkHistory.asStateFlow()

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

    private val REMOTE_RELAY_SIGNATURES = listOf(
        "anydesk.com" to "AnyDesk Remote Control Relay",
        "teamviewer.com" to "TeamViewer Remote Control Relay",
        "rustdesk.com" to "RustDesk Remote Control Relay",
        "airdroid.com" to "AirDroid Remote Access Relay",
        "splashtop.com" to "Splashtop Remote Desktop Relay",
        "zohoassist.com" to "Zoho Assist Remote Relay",
        "screenconnect.com" to "ScreenConnect Remote Relay",
        "logmein.com" to "LogMeIn Remote Access Relay",
        "realvnc.com" to "RealVNC Remote Relay",
        "supremocontrol.com" to "Supremo Remote Relay",
        "todesk.com" to "ToDesk Remote Control Relay",
        "aweray.com" to "AweSun Remote Control Relay",
        "ngrok.io" to "Ngrok Reverse Tunnel (Potential Remote Shell)",
        "ngrok-free.app" to "Ngrok Reverse Tunnel (Potential Remote Shell)",
        "trycloudflare.com" to "Cloudflare Quick Tunnel (Potential Remote Access)",
        "serveo.net" to "Serveo SSH Reverse Tunnel",
        "localtunnel.me" to "LocalTunnel Reverse Proxy",
        "tailscale.com" to "Tailscale Remote Mesh VPN",
        "zerotier.com" to "ZeroTier Remote Virtual Network",
        "duckdns.org" to "DuckDNS Dynamic Host (Common RAT C2)",
        "no-ip.org" to "No-IP Dynamic Host (Common RAT C2)",
    )

    private val ESSENTIAL_SAFE_DOMAINS = setOf(
        // Google Verification, 2FA, Sign-In, Play Services, FCM Push & RCS
        "google.com",
        "googleapis.com",
        "gstatic.com",
        "android.com",
        "pki.goog",
        "gvt1.com",
        "gvt2.com",
        // Incoming Messaging & OTP Delivery
        "whatsapp.net",
        "whatsapp.com",
        "wa.me",
        "telegram.org",
        "t.me",
        "signal.org",
        "truecaller.com",
        // Carrier / IMS / SMS / RCS
        "3gppnetwork.org",
        "jio.com",
        "airtel.in",
        "myvi.in",
        "bsnl.co.in",
        // Indian Banking, UPI & Govt Verification
        "npci.org.in",
        "uidai.gov.in",
        "onlinesbi.sbi",
        "sbi.co.in",
        "hdfcbank.com",
        "icicibank.com",
        "axisbank.com",
        "kotak.com",
        "paytm.com",
        "phonepe.com",
        "razorpay.com",
        "digilocker.gov.in",
    )

    private val TRACKER_DOMAINS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "app-measurement.com",
        "analytics.facebook.com",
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
        "appsflyer.com",
        "clevertap-prod.com",
        "moengage.com",
        "onesignal.com",
        "applovin.com",
        "vungle.com",
        "sentry.io",
        "crashlytics.com",
        "flurry.com",
        "branch.io",
        "adjust.com",
        "inmobi.com",
        "pangle.io",
    )

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _blockTrackers.value = p.getBoolean(KEY_BLOCK_TRACKERS, true)
        _protectEssential.value = p.getBoolean(KEY_PROTECT_ESSENTIAL, true)
        _blockRemoteRelays.value = p.getBoolean(KEY_BLOCK_REMOTE_RELAYS, false)
        _blockedDomains.value = p.getStringSet(KEY_BLOCKED, emptySet())
            ?.map { normalizeDomain(it) }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
        _allowedDomains.value = p.getStringSet(KEY_ALLOWED, emptySet())
            ?.map { normalizeDomain(it) }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
        _totalQueries.value = p.getInt(KEY_TOTAL_QUERIES, 0)
        _blockedCount.value = p.getInt(KEY_BLOCKED_COUNT, 0)

        restoreTrafficLogs(p.getString(KEY_TRAFFIC_LOGS, null))
        restoreAppAudit(p.getString(KEY_APP_AUDIT, null))
        restoreLinkHistory(p.getString(KEY_LINK_HISTORY, null))
        restoreRemoteReport(p.getString(KEY_REMOTE_REPORT, null))
        restoreRemoteAlerts(p.getString(KEY_REMOTE_ALERTS, null))
    }

    fun setVpnRunning(running: Boolean) {
        _vpnRunning.value = running
    }

    fun setBlockTrackers(enabled: Boolean) {
        _blockTrackers.value = enabled
        prefs?.edit()?.putBoolean(KEY_BLOCK_TRACKERS, enabled)?.apply()
    }

    fun setProtectEssential(enabled: Boolean) {
        _protectEssential.value = enabled
        prefs?.edit()?.putBoolean(KEY_PROTECT_ESSENTIAL, enabled)?.apply()
    }

    fun setBlockRemoteRelays(enabled: Boolean) {
        _blockRemoteRelays.value = enabled
        prefs?.edit()?.putBoolean(KEY_BLOCK_REMOTE_RELAYS, enabled)?.apply()
    }

    fun matchRemoteRelay(rawDomain: String): String? {
        val domain = normalizeDomain(rawDomain)
        if (domain.isBlank()) return null
        return REMOTE_RELAY_SIGNATURES.firstOrNull { (suffix, _) -> domainMatches(domain, suffix) }?.second
    }

    fun saveRemoteReport(report: RemoteAccessReport) {
        _remoteReport.value = report
        prefs?.edit()?.putString(KEY_REMOTE_REPORT, encodeRemoteReport(report).toString())?.apply()
    }

    fun clearRemoteAlerts() {
        _remoteAlerts.value = emptyList()
        prefs?.edit()?.putString(KEY_REMOTE_ALERTS, "[]")?.apply()
    }

    fun normalizeDomain(input: String): String =
        input.trim()
            .lowercase(Locale.ROOT)
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore(":")
            .trimEnd('.')

    private fun domainMatches(domain: String, rule: String): Boolean =
        domain == rule || domain.endsWith(".$rule")

    fun blockDomain(domain: String) {
        val clean = normalizeDomain(domain)
        if (clean.isBlank()) return

        val nextAllowed = _allowedDomains.value.filterNot { domainMatches(clean, it) }.toSet()
        val nextBlocked = _blockedDomains.value + clean
        _allowedDomains.value = nextAllowed
        _blockedDomains.value = nextBlocked
        persistRuleSets(nextBlocked, nextAllowed)

        val updatedLogs = _trafficLogs.value.map { ev ->
            if (domainMatches(ev.domain, clean)) {
                ev.copy(
                    blocked = true,
                    category = "Custom Block",
                    reason = "Blocked by your custom rule",
                )
            } else ev
        }
        _trafficLogs.value = updatedLogs
        _remoteAlerts.value = _remoteAlerts.value.map { ev ->
            if (domainMatches(ev.domain, clean)) {
                ev.copy(blocked = true, category = "Custom Block", reason = "Blocked by your custom rule")
            } else ev
        }
        persistTrafficLogs()
        persistRemoteAlerts()
    }

    fun allowDomain(domain: String) {
        val clean = normalizeDomain(domain)
        if (clean.isBlank()) return

        val nextBlocked = _blockedDomains.value.filterNot { domainMatches(clean, it) }.toSet()
        val nextAllowed = _allowedDomains.value + clean
        _blockedDomains.value = nextBlocked
        _allowedDomains.value = nextAllowed
        persistRuleSets(nextBlocked, nextAllowed)

        val updatedLogs = _trafficLogs.value.map { ev ->
            if (domainMatches(ev.domain, clean)) {
                ev.copy(
                    blocked = false,
                    category = "User Allowed",
                    reason = "Allowed by your override rule",
                )
            } else ev
        }
        _trafficLogs.value = updatedLogs
        _remoteAlerts.value = _remoteAlerts.value.map { ev ->
            if (domainMatches(ev.domain, clean)) {
                ev.copy(blocked = false, category = "User Allowed", reason = "Allowed by your override rule")
            } else ev
        }
        persistTrafficLogs()
        persistRemoteAlerts()
    }

    fun removeRule(domain: String) {
        val clean = normalizeDomain(domain)
        if (clean.isBlank()) return
        val nextBlocked = _blockedDomains.value - clean
        val nextAllowed = _allowedDomains.value - clean
        _blockedDomains.value = nextBlocked
        _allowedDomains.value = nextAllowed
        persistRuleSets(nextBlocked, nextAllowed)
    }

    fun addBlockedDomain(domain: String) = blockDomain(domain)

    fun toggleBlockDomain(domain: String) {
        if (isDomainCurrentlyBlocked(domain)) allowDomain(domain) else blockDomain(domain)
    }

    fun isDomainCurrentlyBlocked(rawDomain: String): Boolean = evaluateDomain(rawDomain).blocked

    private fun persistRuleSets(blocked: Set<String>, allowed: Set<String>) {
        prefs?.edit()
            ?.putStringSet(KEY_BLOCKED, HashSet(blocked))
            ?.putStringSet(KEY_ALLOWED, HashSet(allowed))
            ?.apply()
    }

    fun clearLogs() {
        _trafficLogs.value = emptyList()
        _totalQueries.value = 0
        _blockedCount.value = 0
        prefs?.edit()
            ?.putString(KEY_TRAFFIC_LOGS, "[]")
            ?.putInt(KEY_TOTAL_QUERIES, 0)
            ?.putInt(KEY_BLOCKED_COUNT, 0)
            ?.apply()
    }

    fun describeDataTransferred(rawDomain: String): String {
        val d = normalizeDomain(rawDomain)
        return when {
            listOf("doubleclick", "googlesyndication", "googleadservices", "inmobi", "applovin", "unityads", "ironsrc", "vungle", "pangle", "ads.", "adservice").any { it in d } ->
                "Advertising ID, ad clicks, rough location & device model"
            listOf("analytics", "app-measurement", "mixpanel", "amplitude", "adjust", "branch", "appsflyer", "clevertap", "moengage", "flurry", "sentry", "crashlytics", "telemetry", "onesignal").any { it in d } ->
                "App events, screen usage, crash logs, install source & device fingerprint"
            listOf("graph.facebook", "facebook", "instagram", "whatsapp", "meta.", "tiktok", "telegram", "snapchat").any { it in d } ->
                "Encrypted chat/media sync, app activity events & account identifiers"
            listOf("supabase", "growhaz", "googleapis", "gstatic", "google.com", "android.com", "firebase").any { it in d } ->
                "Cloud API requests, auth tokens, app updates & sync payloads"
            listOf("bank", "upi", "paytm", "phonepe", "hdfc", "sbi", "icici").any { it in d } ->
                "Financial API traffic, login session & transaction metadata"
            else ->
                "DNS lookup & encrypted HTTPS request metadata sent to this server"
        }
    }

    /**
     * Evaluates an outgoing DNS domain against user allowlist (highest priority),
     * user blocklist, phishing signatures, high-risk TLD + brand/APK combos,
     * punycode homographs, and optional tracker blocklist.
     */
    fun evaluateDomain(rawDomain: String): DomainDecision {
        val domain = normalizeDomain(rawDomain)
        val dataDesc = describeDataTransferred(domain)
        if (domain.isBlank()) {
            return DomainDecision(false, "Normal", "Allowed", dataDesc)
        }

        // 1) User custom allowlist overrides ALL built-in & tracker blocks
        if (_allowedDomains.value.any { domainMatches(domain, it) }) {
            return DomainDecision(
                blocked = false,
                category = "User Allowed",
                reason = "Allowed by your override rule",
                dataTransferred = dataDesc,
            )
        }

        // 2) User custom blocklist (exact or subdomain match)
        if (_blockedDomains.value.any { domainMatches(domain, it) }) {
            return DomainDecision(
                blocked = true,
                category = "Custom Block",
                reason = "Blocked by your custom rule",
                dataTransferred = dataDesc,
            )
        }

        // 3) Essential OTP, incoming messaging, carrier & Google verification safelist
        if (_protectEssential.value && ESSENTIAL_SAFE_DOMAINS.any { domainMatches(domain, it) }) {
            return DomainDecision(
                blocked = false,
                category = "Protected Essential",
                reason = "Protected for OTPs, incoming messages & Google verification",
                dataTransferred = dataDesc,
            )
        }

        // 3b) Remote Access / Reverse-Tunnel relay tracing (alerts always; blocks when toggle ON)
        val relayName = matchRemoteRelay(domain)
        if (relayName != null) {
            return if (_blockRemoteRelays.value) {
                DomainDecision(
                    blocked = true,
                    category = "Remote Access Relay",
                    reason = "Blocked $relayName (auto-block enabled)",
                    dataTransferred = "Remote screen control, live input commands & device session tunnel to $domain",
                )
            } else {
                DomainDecision(
                    blocked = false,
                    category = "Remote Access Trace",
                    reason = "Traced active connection to $relayName — tap Block to cut access",
                    dataTransferred = "Remote screen control, live input commands & device session tunnel to $domain",
                )
            }
        }

        // 4) Built-in phishing / malware patterns
        if (PHISHING_KEYWORDS.any { it in domain }) {
            return DomainDecision(
                blocked = true,
                category = "Phishing Risk",
                reason = "Matches known banking/KYC/scam phishing pattern",
                dataTransferred = "May steal bank OTPs, login passwords, UPI PINs, or drop malicious APKs",
            )
        }

        // 4) High-risk abuse TLD combined with banking/UPI/APK keyword
        val tld = domain.substringAfterLast(".", "")
        if (tld in HIGH_RISK_TLDS && BRAND_OR_APK_KEYWORDS.any { it in domain }) {
            return DomainDecision(
                blocked = true,
                category = "Suspicious TLD",
                reason = "Disposable .$tld domain impersonating banking/UPI/APK download",
                dataTransferred = "High risk of credential theft, fake KYC forms, or malware payload download",
            )
        }

        // 5) Punycode homograph spoofing attempt
        if ("xn--" in domain) {
            return DomainDecision(
                blocked = true,
                category = "Lookalike Spoof",
                reason = "Punycode homograph domain spoofing a trusted site",
                dataTransferred = "May impersonate a legitimate login page to steal credentials",
            )
        }

        // 6) Optional tracker & ad telemetry blocking
        if (_blockTrackers.value && TRACKER_DOMAINS.any { domainMatches(domain, it) }) {
            return DomainDecision(
                blocked = true,
                category = "Ad / Telemetry Tracker",
                reason = "Blocked third-party tracking SDK collecting usage & device profile",
                dataTransferred = dataDesc,
            )
        }

        // Non-blocked classification
        val cat = when {
            TRACKER_DOMAINS.any { domainMatches(domain, it) } -> "Tracker (Allowed)"
            listOf("supabase", "growhaz", "googleapis", "gstatic", "android").any { it in domain } -> "System / API"
            listOf("whatsapp", "meta", "facebook", "instagram", "telegram").any { it in domain } -> "Messaging"
            else -> "Outgoing"
        }
        return DomainDecision(
            blocked = false,
            category = cat,
            reason = "No threat rule matched — allowed to connect",
            dataTransferred = dataDesc,
        )
    }

    fun recordEvent(
        domain: String,
        blocked: Boolean,
        category: String,
        reason: String,
        dataTransferred: String = "",
        queryType: String = "A",
    ) {
        val clean = normalizeDomain(domain)
        if (clean.isBlank()) return
        val event = DnsTrafficEvent(
            id = idGen.getAndIncrement(),
            domain = clean,
            timestampMs = System.currentTimeMillis(),
            blocked = blocked,
            category = category,
            reason = reason,
            queryType = queryType,
            dataTransferred = dataTransferred.ifBlank { describeDataTransferred(clean) },
        )
        _totalQueries.value += 1
        if (blocked) _blockedCount.value += 1
        _trafficLogs.value = (listOf(event) + _trafficLogs.value).take(MAX_LOGS)
        persistTrafficLogs()
        if (matchRemoteRelay(clean) != null) {
            _remoteAlerts.value = (listOf(event) + _remoteAlerts.value).take(MAX_REMOTE_ALERTS)
            persistRemoteAlerts()
        }
    }

    fun saveAppAudit(summary: AppAuditSummary) {
        _appAudit.value = summary
        prefs?.edit()?.putString(KEY_APP_AUDIT, encodeAppAudit(summary).toString())?.apply()
    }

    fun updateSingleApp(updated: AppRiskInfo) {
        val current = _appAudit.value ?: return
        val replaced = current.apps.map { if (it.packageName == updated.packageName) updated else it }
            .sortedWith(compareByDescending<AppRiskInfo> { it.riskScore }.thenBy { it.appName.lowercase(Locale.ROOT) })
        val next = AppAuditSummary(
            totalScanned = replaced.size,
            highRiskCount = replaced.count { it.riskLevel == "HIGH" },
            mediumRiskCount = replaced.count { it.riskLevel == "MEDIUM" },
            sideloadedCount = replaced.count { it.isSideloaded },
            apps = replaced,
            scannedAtMs = current.scannedAtMs,
        )
        saveAppAudit(next)
    }

    fun recordLinkScan(result: LinkScanResult) {
        val updated = (listOf(result) + _linkHistory.value.filterNot { it.inputUrl == result.inputUrl })
            .take(MAX_LINK_HISTORY)
        _linkHistory.value = updated
        persistLinkHistory(updated)
    }

    private fun persistTrafficLogs() {
        val arr = JSONArray()
        _trafficLogs.value.take(MAX_PERSISTED_LOGS).forEach { ev ->
            arr.put(
                JSONObject()
                    .put("id", ev.id)
                    .put("domain", ev.domain)
                    .put("timestampMs", ev.timestampMs)
                    .put("blocked", ev.blocked)
                    .put("category", ev.category)
                    .put("reason", ev.reason)
                    .put("queryType", ev.queryType)
                    .put("dataTransferred", ev.dataTransferred)
            )
        }
        prefs?.edit()
            ?.putString(KEY_TRAFFIC_LOGS, arr.toString())
            ?.putInt(KEY_TOTAL_QUERIES, _totalQueries.value)
            ?.putInt(KEY_BLOCKED_COUNT, _blockedCount.value)
            ?.apply()
    }

    private fun restoreTrafficLogs(raw: String?) {
        if (raw.isNullOrBlank()) return
        runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<DnsTrafficEvent>()
            var maxId = 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optLong("id", (i + 1).toLong())
                if (id > maxId) maxId = id
                val dom = o.optString("domain")
                list.add(
                    DnsTrafficEvent(
                        id = id,
                        domain = dom,
                        timestampMs = o.optLong("timestampMs", 0L),
                        blocked = o.optBoolean("blocked", false),
                        category = o.optString("category", "Outgoing"),
                        reason = o.optString("reason", ""),
                        queryType = o.optString("queryType", "A"),
                        dataTransferred = o.optString("dataTransferred", describeDataTransferred(dom)),
                    )
                )
            }
            idGen.set(maxId + 1L)
            _trafficLogs.value = list
        }
    }

    private fun encodeAppAudit(summary: AppAuditSummary): JSONObject {
        val appsArr = JSONArray()
        summary.apps.forEach { app ->
            val tagsArr = JSONArray().apply { app.riskTags.forEach { put(it) } }
            val fixesArr = JSONArray().apply { app.fixSteps.forEach { put(it) } }
            val permsArr = JSONArray()
            app.permissions.forEach { p ->
                permsArr.put(
                    JSONObject()
                        .put("permission", p.permission)
                        .put("label", p.label)
                        .put("granted", p.granted)
                        .put("weight", p.weight)
                        .put("whyRisky", p.whyRisky)
                        .put("dataSentToServers", p.dataSentToServers)
                        .put("canRevokeInSettings", p.canRevokeInSettings)
                )
            }
            val trackersArr = JSONArray()
            app.trackers.forEach { t ->
                val doms = JSONArray().apply { t.serverDomains.forEach { put(it) } }
                trackersArr.put(
                    JSONObject()
                        .put("name", t.name)
                        .put("serverDomains", doms)
                        .put("dataCollected", t.dataCollected)
                )
            }
            appsArr.put(
                JSONObject()
                    .put("packageName", app.packageName)
                    .put("appName", app.appName)
                    .put("versionName", app.versionName)
                    .put("installSource", app.installSource)
                    .put("isSideloaded", app.isSideloaded)
                    .put("riskScore", app.riskScore)
                    .put("riskLevel", app.riskLevel)
                    .put("riskTags", tagsArr)
                    .put("hasInternet", app.hasInternet)
                    .put("whyHarmfulSummary", app.whyHarmfulSummary)
                    .put("permissions", permsArr)
                    .put("trackers", trackersArr)
                    .put("fixSteps", fixesArr)
            )
        }
        return JSONObject()
            .put("totalScanned", summary.totalScanned)
            .put("highRiskCount", summary.highRiskCount)
            .put("mediumRiskCount", summary.mediumRiskCount)
            .put("sideloadedCount", summary.sideloadedCount)
            .put("scannedAtMs", summary.scannedAtMs)
            .put("apps", appsArr)
    }

    private fun restoreAppAudit(raw: String?) {
        if (raw.isNullOrBlank()) return
        runCatching {
            val root = JSONObject(raw)
            val appsArr = root.getJSONArray("apps")
            val apps = mutableListOf<AppRiskInfo>()
            for (i in 0 until appsArr.length()) {
                val o = appsArr.getJSONObject(i)
                val tags = mutableListOf<String>()
                o.optJSONArray("riskTags")?.let { a -> for (j in 0 until a.length()) tags.add(a.getString(j)) }
                val fixes = mutableListOf<String>()
                o.optJSONArray("fixSteps")?.let { a -> for (j in 0 until a.length()) fixes.add(a.getString(j)) }
                val perms = mutableListOf<PermissionExposure>()
                o.optJSONArray("permissions")?.let { a ->
                    for (j in 0 until a.length()) {
                        val po = a.getJSONObject(j)
                        perms.add(
                            PermissionExposure(
                                permission = po.optString("permission"),
                                label = po.optString("label"),
                                granted = po.optBoolean("granted", false),
                                weight = po.optInt("weight", 0),
                                whyRisky = po.optString("whyRisky"),
                                dataSentToServers = po.optString("dataSentToServers"),
                                canRevokeInSettings = po.optBoolean("canRevokeInSettings", true),
                            )
                        )
                    }
                }
                val trackers = mutableListOf<TrackerSdkInfo>()
                o.optJSONArray("trackers")?.let { a ->
                    for (j in 0 until a.length()) {
                        val to = a.getJSONObject(j)
                        val doms = mutableListOf<String>()
                        to.optJSONArray("serverDomains")?.let { da ->
                            for (k in 0 until da.length()) doms.add(da.getString(k))
                        }
                        trackers.add(
                            TrackerSdkInfo(
                                name = to.optString("name"),
                                serverDomains = doms,
                                dataCollected = to.optString("dataCollected"),
                            )
                        )
                    }
                }
                apps.add(
                    AppRiskInfo(
                        packageName = o.optString("packageName"),
                        appName = o.optString("appName"),
                        versionName = o.optString("versionName"),
                        installSource = o.optString("installSource"),
                        isSideloaded = o.optBoolean("isSideloaded", false),
                        riskScore = o.optInt("riskScore", 0),
                        riskLevel = o.optString("riskLevel", "SAFE"),
                        riskTags = tags,
                        hasInternet = o.optBoolean("hasInternet", true),
                        whyHarmfulSummary = o.optString("whyHarmfulSummary"),
                        permissions = perms,
                        trackers = trackers,
                        fixSteps = fixes,
                    )
                )
            }
            _appAudit.value = AppAuditSummary(
                totalScanned = root.optInt("totalScanned", apps.size),
                highRiskCount = root.optInt("highRiskCount", 0),
                mediumRiskCount = root.optInt("mediumRiskCount", 0),
                sideloadedCount = root.optInt("sideloadedCount", 0),
                apps = apps,
                scannedAtMs = root.optLong("scannedAtMs", System.currentTimeMillis()),
            )
        }
    }

    private fun persistLinkHistory(list: List<LinkScanResult>) {
        val arr = JSONArray()
        list.forEach { r ->
            val chain = JSONArray().apply { r.redirectChain.forEach { put(it) } }
            val findings = JSONArray().apply { r.findings.forEach { put(it) } }
            arr.put(
                JSONObject()
                    .put("inputUrl", r.inputUrl)
                    .put("finalUrl", r.finalUrl)
                    .put("redirectChain", chain)
                    .put("riskScore", r.riskScore)
                    .put("verdict", r.verdict)
                    .put("findings", findings)
                    .put("scannedAtMs", r.scannedAtMs)
            )
        }
        prefs?.edit()?.putString(KEY_LINK_HISTORY, arr.toString())?.apply()
    }

    private fun restoreLinkHistory(raw: String?) {
        if (raw.isNullOrBlank()) return
        runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<LinkScanResult>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val chain = mutableListOf<String>()
                o.optJSONArray("redirectChain")?.let { a -> for (j in 0 until a.length()) chain.add(a.getString(j)) }
                val findings = mutableListOf<String>()
                o.optJSONArray("findings")?.let { a -> for (j in 0 until a.length()) findings.add(a.getString(j)) }
                list.add(
                    LinkScanResult(
                        inputUrl = o.optString("inputUrl"),
                        finalUrl = o.optString("finalUrl"),
                        redirectChain = chain,
                        riskScore = o.optInt("riskScore", 0),
                        verdict = o.optString("verdict", "SAFE"),
                        findings = findings,
                        scannedAtMs = o.optLong("scannedAtMs", 0L),
                    )
                )
            }
            _linkHistory.value = list
        }
    }

    private fun encodeRemoteReport(report: RemoteAccessReport): JSONObject {
        val findingsArr = JSONArray()
        report.findings.forEach { f ->
            findingsArr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("severity", f.severity)
                    .put("vector", f.vector)
                    .put("title", f.title)
                    .put("detail", f.detail)
                    .put("traceTarget", f.traceTarget)
                    .put("packageName", f.packageName ?: "")
                    .put("actionType", f.actionType)
            )
        }
        val passedArr = JSONArray().apply { report.passedChecks.forEach { put(it) } }
        return JSONObject()
            .put("overallStatus", report.overallStatus)
            .put("criticalCount", report.criticalCount)
            .put("highCount", report.highCount)
            .put("mediumCount", report.mediumCount)
            .put("findings", findingsArr)
            .put("passedChecks", passedArr)
            .put("scannedAtMs", report.scannedAtMs)
    }

    private fun restoreRemoteReport(raw: String?) {
        if (raw.isNullOrBlank()) return
        runCatching {
            val root = JSONObject(raw)
            val findings = mutableListOf<RemoteAccessFinding>()
            root.optJSONArray("findings")?.let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val pkg = o.optString("packageName").ifBlank { null }
                    findings.add(
                        RemoteAccessFinding(
                            id = o.optString("id"),
                            severity = o.optString("severity", "MEDIUM"),
                            vector = o.optString("vector"),
                            title = o.optString("title"),
                            detail = o.optString("detail"),
                            traceTarget = o.optString("traceTarget"),
                            packageName = pkg,
                            actionType = o.optString("actionType", "APP_SETTINGS"),
                        )
                    )
                }
            }
            val passed = mutableListOf<String>()
            root.optJSONArray("passedChecks")?.let { a ->
                for (i in 0 until a.length()) passed.add(a.getString(i))
            }
            _remoteReport.value = RemoteAccessReport(
                overallStatus = root.optString("overallStatus", "CLEAR"),
                criticalCount = root.optInt("criticalCount", 0),
                highCount = root.optInt("highCount", 0),
                mediumCount = root.optInt("mediumCount", 0),
                findings = findings,
                passedChecks = passed,
                scannedAtMs = root.optLong("scannedAtMs", System.currentTimeMillis()),
            )
        }
    }

    private fun persistRemoteAlerts() {
        val arr = JSONArray()
        _remoteAlerts.value.take(MAX_REMOTE_ALERTS).forEach { ev ->
            arr.put(
                JSONObject()
                    .put("id", ev.id)
                    .put("domain", ev.domain)
                    .put("timestampMs", ev.timestampMs)
                    .put("blocked", ev.blocked)
                    .put("category", ev.category)
                    .put("reason", ev.reason)
                    .put("queryType", ev.queryType)
                    .put("dataTransferred", ev.dataTransferred)
            )
        }
        prefs?.edit()?.putString(KEY_REMOTE_ALERTS, arr.toString())?.apply()
    }

    private fun restoreRemoteAlerts(raw: String?) {
        if (raw.isNullOrBlank()) return
        runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<DnsTrafficEvent>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val dom = o.optString("domain")
                list.add(
                    DnsTrafficEvent(
                        id = o.optLong("id", (i + 1).toLong()),
                        domain = dom,
                        timestampMs = o.optLong("timestampMs", 0L),
                        blocked = o.optBoolean("blocked", false),
                        category = o.optString("category", "Remote Access Trace"),
                        reason = o.optString("reason", ""),
                        queryType = o.optString("queryType", "A"),
                        dataTransferred = o.optString("dataTransferred", describeDataTransferred(dom)),
                    )
                )
            }
            _remoteAlerts.value = list
        }
    }
}
