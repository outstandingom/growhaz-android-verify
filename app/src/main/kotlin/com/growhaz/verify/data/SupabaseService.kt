package com.growhaz.verify.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.SecureRandom
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Lightweight OkHttp + org.json Supabase REST, Auth & Edge Function client.
 * Database-first: calls `db-doc-verify` and falls back directly to Supabase `verified_documents`
 * with on-device SHA-256 + word-hash matching so verification always works without blockchain!
 */
class SupabaseService(private val settingsStore: SettingsStore) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun baseUrl(): String = settingsStore.loadSettings().supabaseUrl.trimEnd('/')
    private fun anonKey(): String = settingsStore.loadSettings().supabaseAnonKey.trim()

    suspend fun signIn(email: String, password: String): AuthSession = withContext(Dispatchers.IO) {
        val body = JSONObject().put("email", email.trim()).put("password", password)
        val req = Request.Builder()
            .url("${baseUrl()}/auth/v1/token?grant_type=password")
            .addHeader("apikey", anonKey())
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType))
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    val j = JSONObject(raw)
                    j.optString("error_description").ifBlank { j.optString("msg").ifBlank { j.optString("message") } }
                }.getOrDefault(raw)
                throw IllegalStateException(msg.ifBlank { "Sign in failed (HTTP ${resp.code})" })
            }
            val j = JSONObject(raw)
            val user = j.getJSONObject("user")
            val session = AuthSession(
                accessToken = j.getString("access_token"),
                refreshToken = j.optString("refresh_token", ""),
                userId = user.getString("id"),
                email = user.optString("email", email.trim()),
            )
            settingsStore.saveSession(session)
            session
        }
    }

    suspend fun signUp(email: String, password: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("email", email.trim()).put("password", password)
        val req = Request.Builder()
            .url("${baseUrl()}/auth/v1/signup")
            .addHeader("apikey", anonKey())
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType))
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching { JSONObject(raw).optString("msg").ifBlank { JSONObject(raw).optString("message") } }.getOrDefault(raw)
                throw IllegalStateException(msg.ifBlank { "Registration failed (HTTP ${resp.code})" })
            }
            "Account created. Check your email to confirm, then sign in."
        }
    }

    private fun generateTrackingId(): String {
        val date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
        val bytes = ByteArray(4).also { SecureRandom().nextBytes(it) }
        val hex = bytes.joinToString("") { "%02X".format(it) }
        return "GHZ-$date-$hex"
    }

    suspend fun issueDocument(
        fileName: String,
        fileBytes: ByteArray,
        extractedText: String,
        ocrModel: String,
        anchorOnBlockchain: Boolean,
        anchorProcessOnBlockchain: Boolean,
    ): VerifyOutcome = withContext(Dispatchers.IO) {
        val session = settingsStore.loadSession() ?: throw IllegalStateException("Please sign in first.")
        val fp = HashEngine.buildFingerprint(extractedText, fileBytes)

        // 1) Try Edge Function `db-doc-verify`
        val edgePayload = JSONObject().apply {
            put("mode", "issue")
            put("fileName", fileName)
            put("fileHash", fp.fileHash)
            put("extractedText", extractedText)
            put("ocrModel", ocrModel)
            put("anchorOnBlockchain", anchorOnBlockchain)
            put("anchorProcessOnBlockchain", anchorProcessOnBlockchain)
        }
        val edgeRes = callEdgeFunction(session.accessToken, edgePayload)
        if (edgeRes != null) return@withContext parseEdgeResponse(edgeRes, ocrModel)

        // 2) Direct Supabase Database fallback (100% database-first, works even before Edge Function deploy)
        val trackingId = generateTrackingId()
        val wordHashesJson = JSONArray().apply {
            fp.wordHashes.forEach { put(JSONObject().put("i", it.i).put("h", it.h)) }
        }
        val chunkHashesJson = JSONArray().apply {
            fp.chunkHashes.forEach { put(JSONObject().put("index", it.index).put("hash", it.hash)) }
        }
        val shingleJson = JSONArray().apply { fp.shingleHashes.forEach { put(it) } }
        val namedObj = JSONObject().apply { fp.criticalFields.namedFields.forEach { (k, v) -> put(k, v) } }
        val critObj = JSONObject()
            .put("named_fields", namedObj)
            .put("emails", JSONArray(fp.criticalFields.emails))
            .put("dates", JSONArray(fp.criticalFields.dates))
            .put("codes", JSONArray(fp.criticalFields.codes))
            .put("numbers", JSONArray(fp.criticalFields.numbers))

        val docType = HashEngine.detectDocumentType(extractedText)
        val rowBody = JSONObject()
            .put("user_id", session.userId)
            .put("document_name", fileName)
            .put("document_type", docType)
            .put("file_hash", fp.fileHash)
            .put("content_hash", fp.contentHash)
            .put("merkle_root", fp.merkleRoot)
            .put("normalized_text", fp.normalizedText)
            .put("critical_fields", critObj)
            .put("chunk_hashes", chunkHashesJson)
            .put("word_hashes", wordHashesJson)
            .put("shingle_hashes", shingleJson)
            .put("word_count", fp.wordCount)
            .put("anchor_on_blockchain", anchorOnBlockchain)
            .put("anchor_process_on_blockchain", anchorProcessOnBlockchain)
            .put("ocr_model", ocrModel)
            .put("status", if (anchorOnBlockchain) "pending" else "verified")
            .put("anchor_status", if (anchorOnBlockchain) "pending" else "offchain_db")
            .put("tracking_id", trackingId)

        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/verified_documents")
            .addHeader("apikey", anonKey())
            .addHeader("Authorization", "Bearer ${session.accessToken}")
            .addHeader("Prefer", "return=representation")
            .addHeader("Content-Type", "application/json")
            .post(rowBody.toString().toRequestBody(jsonType))
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Database insert failed (HTTP ${resp.code}): ${raw.take(180)}")
            }
            val inserted = JSONArray(raw).optJSONObject(0)
            VerifyOutcome(
                documentId = inserted?.optString("id"),
                documentType = docType,
                trackingId = trackingId,
                status = if (anchorOnBlockchain) "submitted" else "verified",
                explanation = "Saved ${fp.wordCount} word hashes & Merkle root to the GrowHaz Database Ledger.",
                verificationMode = if (anchorOnBlockchain) "blockchain_and_db" else "database_ledger",
                ocrModel = ocrModel,
                fileHash = fp.fileHash,
                contentHash = fp.contentHash,
                verificationScore = null,
                scoreBreakdown = null,
                wordDiffs = emptyList(),
            )
        }
    }

    suspend fun verifyDocument(
        fileName: String,
        fileBytes: ByteArray,
        extractedText: String,
        ocrModel: String,
        trackingId: String,
    ): VerifyOutcome = withContext(Dispatchers.IO) {
        val session = settingsStore.loadSession() ?: throw IllegalStateException("Please sign in first.")
        val fp = HashEngine.buildFingerprint(extractedText, fileBytes)

        // 1) Try Edge Function `db-doc-verify`
        val edgePayload = JSONObject().apply {
            put("mode", "verify")
            put("fileName", fileName)
            put("fileHash", fp.fileHash)
            put("extractedText", extractedText)
            put("ocrModel", ocrModel)
            put("trackingId", trackingId.trim())
        }
        val edgeRes = callEdgeFunction(session.accessToken, edgePayload)
        if (edgeRes != null) return@withContext parseEdgeResponse(edgeRes, ocrModel)

        // 2) Fallback: Fetch candidate documents directly from Supabase & match word hashes on-device
        val candidates = mutableListOf<JSONObject>()
        if (trackingId.isNotBlank()) {
            val enc = URLEncoder.encode(trackingId.trim(), "UTF-8")
            candidates += restSelectArray(session.accessToken, "verified_documents?tracking_id=eq.$enc&select=*")
        }
        if (candidates.isEmpty()) {
            val filter = "or=(file_hash.eq.${fp.fileHash},content_hash.eq.${fp.contentHash},merkle_root.eq.${fp.merkleRoot})"
            candidates += restSelectArray(session.accessToken, "verified_documents?$filter&select=*&limit=5")
        }
        if (candidates.isEmpty()) {
            candidates += restSelectArray(session.accessToken, "verified_documents?select=*&order=created_at.desc&limit=50")
        }

        var best: VerifyOutcome? = null
        for (doc in candidates) {
            val outcome = HashEngine.scoreDocumentLocal(fp, doc, ocrModel)
            if (best == null || (outcome.verificationScore ?: 0.0) > (best.verificationScore ?: 0.0)) {
                best = outcome
            }
        }

        if (best == null || (best.verificationScore ?: 0.0) < 35.0) {
            return@withContext VerifyOutcome(
                documentId = null,
                documentType = HashEngine.detectDocumentType(extractedText),
                trackingId = trackingId.trim().takeIf { it.isNotBlank() },
                status = "tampered",
                explanation = "No matching record found in the GrowHaz Database Ledger.",
                verificationMode = "database_ledger",
                ocrModel = ocrModel,
                fileHash = fp.fileHash,
                contentHash = fp.contentHash,
                verificationScore = 0.0,
                scoreBreakdown = null,
                wordDiffs = emptyList(),
            )
        }
        best
    }

    suspend fun fetchHistory(): Pair<List<HistoryDoc>, List<HistoryLog>> = withContext(Dispatchers.IO) {
        val session = settingsStore.loadSession() ?: return@withContext emptyList<HistoryDoc>() to emptyList()
        val docsArr = runCatching {
            restSelectArray(
                session.accessToken,
                "verified_documents?select=id,document_name,tracking_id,status,word_count,anchor_on_blockchain,ocr_model&order=created_at.desc&limit=25"
            )
        }.getOrDefault(emptyList())
        val logsArr = runCatching {
            restSelectArray(
                session.accessToken,
                "verification_logs?select=id,document_name,status,verification_score&order=created_at.desc&limit=20"
            )
        }.getOrDefault(emptyList())

        val docs = docsArr.map { j ->
            HistoryDoc(
                id = j.optString("id"),
                documentName = j.optString("document_name", "document"),
                trackingId = j.optString("tracking_id", "—"),
                status = j.optString("status", "verified"),
                wordCount = j.optInt("word_count", 0),
                anchorOnBlockchain = j.optBoolean("anchor_on_blockchain", false),
                ocrModel = j.optString("ocr_model", ""),
            )
        }
        val logs = logsArr.map { j ->
            HistoryLog(
                id = j.optString("id"),
                documentName = j.optString("document_name", "document"),
                status = j.optString("status", "unknown"),
                verificationScore = j.optDouble("verification_score", 0.0),
            )
        }
        docs to logs
    }

    suspend fun fetchProfileBundle(): ProfileBundle = withContext(Dispatchers.IO) {
        val session = settingsStore.loadSession() ?: throw IllegalStateException("Please sign in first.")
        val profArr = runCatching {
            restSelectArray(
                session.accessToken,
                "profiles?user_id=eq.${session.userId}&select=id,user_id,full_name,phone&limit=1"
            )
        }.getOrDefault(emptyList())
        val pObj = profArr.firstOrNull()
        val profileInfo = UserProfileInfo(
            id = pObj?.optString("id").orEmpty(),
            userId = session.userId,
            fullName = pObj?.optString("full_name")?.takeIf { it.isNotBlank() && it != "null" }
                ?: session.email.substringBefore("@").ifBlank { "GrowHaz User" },
            email = session.email,
            phone = pObj?.optString("phone")?.takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
        )

        val reportsArr = runCatching {
            restSelectArray(
                session.accessToken,
                "security_reports?select=id,website_url,scan_type,risk_level,vulnerabilities_found,scanned_at,report_status,report_url,report_data&order=scanned_at.desc&limit=30"
            )
        }.getOrDefault(emptyList())
        val reports = reportsArr.map { j ->
            val reportData = j.optJSONObject("report_data")
            val findings = extractReportFindings(reportData)
            SecurityReportItem(
                id = j.optString("id"),
                websiteUrl = j.optString("website_url", "—"),
                scanType = j.optString("scan_type", "Security Scan"),
                riskLevel = j.optString("risk_level", "unknown"),
                vulnerabilitiesFound = j.optInt("vulnerabilities_found", 0),
                scannedAt = j.optString("scanned_at", ""),
                reportStatus = j.optString("report_status", "ready"),
                reportUrl = j.optString("report_url").takeIf { it.isNotBlank() && it != "null" },
                summaryFindings = findings,
            )
        }

        val purchasesArr = runCatching {
            restSelectArray(
                session.accessToken,
                "purchases?select=id,service_name,service_type,price,status,purchased_at&order=purchased_at.desc&limit=25"
            )
        }.getOrDefault(emptyList())
        val purchases = purchasesArr.map { j ->
            PurchaseItem(
                id = j.optString("id"),
                serviceName = j.optString("service_name", "GrowHaz Service"),
                serviceType = j.optString("service_type", "service"),
                price = j.optDouble("price", 0.0),
                status = j.optString("status", "active"),
                purchasedAt = j.optString("purchased_at", ""),
            )
        }

        val (docs, logs) = fetchHistory()
        ProfileBundle(
            profile = profileInfo,
            reports = reports,
            documents = docs,
            logs = logs,
            purchases = purchases,
        )
    }

    suspend fun updateProfile(profileId: String, fullName: String, phone: String): Boolean = withContext(Dispatchers.IO) {
        val session = settingsStore.loadSession() ?: return@withContext false
        if (profileId.isBlank()) return@withContext false
        val body = JSONObject()
            .put("full_name", fullName.trim())
            .put("phone", if (phone.isBlank()) JSONObject.NULL else phone.trim())
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/profiles?id=eq.$profileId")
            .addHeader("apikey", anonKey())
            .addHeader("Authorization", "Bearer ${session.accessToken}")
            .addHeader("Content-Type", "application/json")
            .patch(body.toString().toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { resp -> resp.isSuccessful }
    }

    private fun extractReportFindings(data: JSONObject?): List<String> {
        if (data == null) return emptyList()
        val out = mutableListOf<String>()

        data.optString("summary").takeIf { it.isNotBlank() && it != "null" }?.let {
            out.add(it.take(260))
        }

        fun collectArray(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                if (out.size >= 15) return
                val item = arr.opt(i)
                when (item) {
                    is String -> if (item.isNotBlank()) out.add(item.take(220))
                    is JSONObject -> {
                        val sev = item.optString("severity").ifBlank { item.optString("risk") }
                        val title = item.optString("title")
                            .ifBlank { item.optString("name") }
                            .ifBlank { item.optString("type") }
                            .ifBlank { item.optString("description") }
                        if (title.isNotBlank()) {
                            val prefix = if (sev.isNotBlank() && sev != "null") "[${sev.uppercase()}] " else ""
                            out.add("$prefix${title.take(200)}")
                        }
                    }
                }
            }
        }

        collectArray(data.optJSONArray("vulnerabilities"))
        collectArray(data.optJSONArray("findings"))
        data.optJSONObject("v5_raw_report")?.let { raw ->
            collectArray(raw.optJSONArray("findings"))
            collectArray(raw.optJSONArray("vulnerabilities"))
        }
        return out.distinct().take(15)
    }

    private fun callEdgeFunction(accessToken: String, payload: JSONObject): JSONObject? {
        return try {
            val req = Request.Builder()
                .url("${baseUrl()}/functions/v1/db-doc-verify")
                .addHeader("apikey", anonKey())
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                val j = JSONObject(raw)
                if (j.has("error")) null else j
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun restSelectArray(accessToken: String, query: String): List<JSONObject> {
        val req = Request.Builder()
            .url("${baseUrl()}/rest/v1/$query")
            .addHeader("apikey", anonKey())
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val arr = JSONArray(resp.body?.string().orEmpty())
            return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }
    }

    private fun parseEdgeResponse(j: JSONObject, fallbackOcrModel: String): VerifyOutcome {
        val validation = j.optJSONObject("validation")
        val bd = j.optJSONObject("score_breakdown")
        val diffsArr = j.optJSONArray("word_diffs")
        val diffs = if (diffsArr != null) {
            (0 until diffsArr.length()).mapNotNull { i ->
                val d = diffsArr.optJSONObject(i) ?: return@mapNotNull null
                WordDiff(d.optString("type"), d.optString("expected"), d.optString("actual"))
            }
        } else emptyList()

        val scoreBreakdown = if (bd != null && bd.has("word_hash_match_percent")) {
            val misArr = bd.optJSONArray("mismatched_fields")
            val mis = if (misArr != null) (0 until misArr.length()).map { misArr.optString(it) } else emptyList()
            ScoreBreakdown(
                overallScore = bd.optDouble("overall_score", j.optDouble("verification_score", 0.0)),
                textScore = bd.optDouble("text_score", 0.0),
                chunkScore = bd.optDouble("chunk_score", 0.0),
                wordHashMatchPercent = bd.optDouble("word_hash_match_percent", 0.0),
                wordHashSequencePercent = bd.optDouble("word_hash_sequence_percent", 0.0),
                matchedWordCount = bd.optInt("matched_word_count", 0),
                expectedWordCount = bd.optInt("expected_word_count", 0),
                uploadedWordCount = bd.optInt("uploaded_word_count", 0),
                missingWordCount = bd.optInt("missing_word_count", 0),
                addedWordCount = bd.optInt("added_word_count", 0),
                fileHashMatch = bd.optBoolean("file_hash_match", false),
                contentHashMatch = bd.optBoolean("content_hash_match", false),
                merkleRootMatch = bd.optBoolean("merkle_root_match", false),
                criticalFieldsMatch = bd.optBoolean("critical_fields_match", true),
                mismatchedFields = mis,
                matchTier = bd.optString("match_tier", ""),
            )
        } else null

        return VerifyOutcome(
            documentId = j.optString("document_id").takeIf { it.isNotBlank() && it != "null" },
            documentType = j.optString("document_type", "document"),
            trackingId = j.optString("tracking_id").takeIf { it.isNotBlank() && it != "null" },
            status = validation?.optString("status") ?: "verified",
            explanation = validation?.optString("explanation") ?: "",
            verificationMode = j.optString("verification_mode", "database_ledger"),
            ocrModel = j.optString("ocr_model", fallbackOcrModel),
            fileHash = j.optString("file_hash", ""),
            contentHash = j.optString("content_hash", ""),
            verificationScore = if (j.has("verification_score") && !j.isNull("verification_score")) j.optDouble("verification_score") else null,
            scoreBreakdown = scoreBreakdown,
            wordDiffs = diffs,
        )
    }
}
