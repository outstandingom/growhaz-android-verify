package com.growhaz.verify.armor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Link & Download Threat Analyzer.
 * Safely unshortens URLs via non-body HEAD/GET redirect tracing (never downloads APKs/payloads)
 * and evaluates phishing keywords, brand impersonation, raw IP hosts, punycode, and APK links.
 */
object LinkGuardEngine {

    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val SHORTENERS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "rb.gy", "is.gd", "cutt.ly", "goo.gl", "ow.ly", "shorturl.at",
    )

    private val RISKY_TLDS = setOf(
        "tk", "ml", "ga", "cf", "gq", "zip", "mov", "top", "xyz", "click", "buzz", "loan", "shop",
    )

    private val IPV4_RE = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")

    private val OFFICIAL_BRAND_DOMAINS = mapOf(
        "sbi" to listOf("onlinesbi.sbi", "sbi.co.in"),
        "hdfc" to listOf("hdfcbank.com"),
        "icici" to listOf("icicibank.com"),
        "paytm" to listOf("paytm.com"),
        "phonepe" to listOf("phonepe.com"),
        "gpay" to listOf("pay.google.com", "google.com"),
        "uidai" to listOf("uidai.gov.in"),
        "aadhaar" to listOf("uidai.gov.in"),
        "growhaz" to listOf("growhaz.com"),
    )

    private val SCAM_KEYWORDS = listOf(
        "kyc", "otp", "verify", "suspended", "blocked", "reward", "lottery",
        "free-recharge", "cashback", "prize", "refund", "claim", "urgent", "login", "mod-apk",
    )

    private val DANGEROUS_EXTS = listOf(".apk", ".exe", ".scr", ".bat", ".vbs", ".zip", ".rar")

    fun extractFirstUrl(rawInput: String): String {
        val urlRegex = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
        return urlRegex.find(rawInput)?.value?.trim() ?: rawInput.trim()
    }

    suspend fun analyzeLink(rawInput: String): LinkScanResult = withContext(Dispatchers.IO) {
        var url = extractFirstUrl(rawInput)
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            url = "https://$url"
        }

        val redirects = mutableListOf(url)
        var current = url

        // Safely follow up to 5 HTTP redirect hops without downloading response body
        repeat(5) {
            val next = fetchRedirectLocation(current) ?: return@repeat
            if (next.isBlank() || next in redirects) return@repeat
            redirects.add(next)
            current = next
        }

        val findings = mutableListOf<String>()
        var score = 0

        val parsed = runCatching { URI(current) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase(Locale.ROOT) ?: "https"
        val host = parsed?.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: current.lowercase(Locale.ROOT)
        val path = parsed?.path?.lowercase(Locale.ROOT).orEmpty()
        val query = parsed?.query?.lowercase(Locale.ROOT).orEmpty()
        val combined = "$host$path?$query"
        val tld = host.substringAfterLast(".", "")

        // 1) Plain HTTP check
        if (scheme == "http") {
            score += 20
            findings.add("Unencrypted HTTP connection (no TLS/HTTPS security).")
        }

        // 2) Shortener expansion
        val origHost = runCatching { URI(url).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        if (origHost in SHORTENERS && redirects.size > 1) {
            score += 15
            findings.add("Shortened URL ($origHost) redirected to $host.")
        } else if (origHost in SHORTENERS) {
            score += 20
            findings.add("Shortened URL hides true destination ($origHost).")
        }

        // 3) Raw IP host
        if (IPV4_RE.matches(host)) {
            score += 45
            findings.add("Uses a raw IP address ($host) instead of a registered domain.")
        }

        // 4) Punycode / Homograph spoof
        if ("xn--" in host) {
            score += 45
            findings.add("Punycode lookalike domain detected (possible brand spoofing).")
        }

        // 5) Direct executable / APK download check
        val hitExt = DANGEROUS_EXTS.firstOrNull { path.endsWith(it) || "$it?" in combined }
        if (hitExt != null) {
            score += 55
            findings.add("Direct downloadable file ($hitExt) — suspicious app/malware download risk.")
        }

        // 6) Brand impersonation check
        for ((brand, official) in OFFICIAL_BRAND_DOMAINS) {
            if (brand in host && official.none { host == it || host.endsWith(".$it") }) {
                score += 45
                findings.add("Possible '$brand' impersonation — not an official domain (${official.joinToString()}).")
                break
            }
        }

        // 7) Phishing / urgency keywords
        val matchedKeywords = SCAM_KEYWORDS.filter { it in combined }
        if (matchedKeywords.isNotEmpty() && OFFICIAL_BRAND_DOMAINS.values.flatten().none { host == it || host.endsWith(".$it") }) {
            score += if (matchedKeywords.size >= 2) 35 else 20
            findings.add("Suspicious keyword(s): ${matchedKeywords.take(4).joinToString(", ")}.")
        }

        // 8) High-risk abusive TLD
        if (tld in RISKY_TLDS) {
            score += 25
            findings.add("Uses a high-risk top-level domain (.$tld) frequently abused in phishing.")
        }

        // 9) Excessively long/obfuscated subdomain chain
        if (host.count { it == '.' } >= 4) {
            score += 20
            findings.add("Unusual multi-level subdomain chain (possible spoofing).")
        }

        val capped = score.coerceIn(0, 100)
        val verdict = when {
            capped >= 60 -> "DANGEROUS"
            capped >= 25 -> "SUSPICIOUS"
            else -> "SAFE"
        }

        if (findings.isEmpty()) {
            findings.add("No phishing, spoofing, or suspicious APK download patterns detected.")
        }

        LinkScanResult(
            inputUrl = url,
            finalUrl = current,
            redirectChain = redirects,
            riskScore = capped,
            verdict = verdict,
            findings = findings,
        )
    }

    private fun fetchRedirectLocation(url: String): String? {
        return try {
            val req = Request.Builder().url(url).head().build()
            client.newCall(req).execute().use { resp ->
                if (resp.code in 300..399) {
                    val loc = resp.header("Location") ?: return null
                    if (loc.startsWith("http", ignoreCase = true)) loc
                    else URI(url).resolve(loc).toString()
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
