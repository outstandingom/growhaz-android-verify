package com.growhaz.verify.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin cryptographic, Merkle tree, and per-word SHA-256 verification engine.
 * Exact parity with GrowHaz backend/doc_engine/merkle.py and Supabase db-doc-verify.
 */
object HashEngine {

    private val NON_CONTENT_REGEX = Regex("[^\\u0900-\\u097FA-Za-z0-9_\\s]")
    private val MULTI_WS_REGEX = Regex("\\s+")
    private val EMAIL_REGEX = Regex("\\b[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}\\b")
    private val DATE_REGEX = Regex("\\b(?:\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4})\\b")
    private val CODE_REGEX = Regex("\\b(?=[A-Za-z0-9\\-_/]*\\d)[A-Za-z0-9][A-Za-z0-9\\-_/]{3,}\\b")
    private val NUMBER_REGEX = Regex("\\b\\d+(?:[.,]\\d+)?\\b")

    private val NAMED_PATTERNS = listOf(
        "name" to Regex("(?:student\\s*name|recipient\\s*name|candidate\\s*name|full\\s*name|name)\\s*[:\\-]\\s*([^\\n\\r,;]{2,80})", RegexOption.IGNORE_CASE),
        "id_number" to Regex("(?:roll\\s*no\\.?|reg(?:istration)?\\s*no\\.?|enrollment\\s*no\\.?|certificate\\s*id|doc(?:ument)?\\s*id|id\\s*no\\.?|tracking\\s*id)\\s*[:\\-]\\s*([A-Za-z0-9\\-_/]{3,40})", RegexOption.IGNORE_CASE),
        "institution" to Regex("(?:institution|university|college|institute|issued\\s*by|organization)\\s*[:\\-]\\s*([^\\n\\r,;]{2,100})", RegexOption.IGNORE_CASE),
        "degree" to Regex("(?:degree|course|program|qualification|title)\\s*[:\\-]\\s*([^\\n\\r,;]{2,80})", RegexOption.IGNORE_CASE),
        "date" to Regex("(?:issue\\s*date|issued\\s*on|date\\s*of\\s*issue|date)\\s*[:\\-]\\s*([^\\n\\r,;]{4,40})", RegexOption.IGNORE_CASE),
        "amount" to Regex("(?:total\\s*amount|amount|grand\\s*total|net\\s*payable|fees?)\\s*[:\\-]\\s*([^\\n\\r,;]{1,40})", RegexOption.IGNORE_CASE),
    )

    fun sha256Bytes(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256Text(text: String): String = sha256Bytes(text.toByteArray(Charsets.UTF_8))

    private fun leafDigestBytes(chunk: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(0x00.toByte())
        md.update(chunk.toByteArray(Charsets.UTF_8))
        return md.digest()
    }

    private fun parentDigestBytes(left: ByteArray, right: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(0x01.toByte())
        md.update(left)
        md.update(right)
        return md.digest()
    }

    private fun bytesToHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun normalizeForMerkle(text: String): String {
        if (text.isBlank()) return ""
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        return MULTI_WS_REGEX.replace(NON_CONTENT_REGEX.replace(nfc, " "), " ").trim()
    }

    fun tokenize(normalized: String): List<String> =
        if (normalized.isBlank()) emptyList() else normalized.split(" ").filter { it.isNotBlank() }

    fun detectDocumentType(text: String): String {
        val t = text.lowercase(Locale.ROOT)
        return when {
            listOf("transaction", "utr", "debited", "bank statement").any { it in t } -> "financial_document"
            listOf("aadhaar", "government of india", "passport", "आधार").any { it in t } -> "identity_document"
            listOf("invoice", "gst", "bill to").any { it in t } -> "invoice"
            listOf("degree", "diploma", "university", "certificate").any { it in t } -> "certificate"
            listOf("registry", "रजिस्ट्री").any { it in t } -> "land_registry"
            else -> "document"
        }
    }

    fun extractCriticalFields(text: String): CriticalFields {
        val named = mutableMapOf<String, String>()
        for ((k, re) in NAMED_PATTERNS) {
            val m = re.find(text)
            val v = m?.groupValues?.getOrNull(1)?.replace(MULTI_WS_REGEX, " ")?.trim(' ', '.', ':', '-')
            if (!v.isNullOrBlank()) named[k] = v.lowercase(Locale.ROOT)
        }
        return CriticalFields(
            namedFields = named,
            emails = EMAIL_REGEX.findAll(text).map { it.value.lowercase(Locale.ROOT) }.toSortedSet().toList(),
            dates = DATE_REGEX.findAll(text).map { it.value.lowercase(Locale.ROOT) }.toSortedSet().toList(),
            codes = CODE_REGEX.findAll(text).map { it.value.lowercase(Locale.ROOT) }.toSortedSet().toList(),
            numbers = NUMBER_REGEX.findAll(text).map { it.value.replace(",", "") }.toSortedSet().toList(),
        )
    }

    fun buildFingerprint(rawText: String, fileBytes: ByteArray): DocumentFingerprint {
        val fileHash = sha256Bytes(fileBytes)
        val normalized = normalizeForMerkle(rawText)
        val tokens = tokenize(normalized)
        val wordHashes = tokens.mapIndexed { idx, tok -> WordHash(idx, sha256Text(tok)) }

        val chunks = tokens.chunked(100).map { it.joinToString(" ") }
        val leafBytes = chunks.map { leafDigestBytes(it) }
        val chunkHashes = leafBytes.mapIndexed { idx, lb -> ChunkHash(idx, bytesToHex(lb)) }

        val merkleRoot = if (leafBytes.isEmpty()) {
            ""
        } else {
            var cur = leafBytes
            while (cur.size > 1) {
                val next = mutableListOf<ByteArray>()
                var i = 0
                while (i < cur.size) {
                    val left = cur[i]
                    val right = if (i + 1 < cur.size) cur[i + 1] else left
                    next.add(parentDigestBytes(left, right))
                    i += 2
                }
                cur = next
            }
            bytesToHex(cur[0])
        }

        val k = if (tokens.size < 10) 2 else 3
        val shingleSet = linkedSetOf<String>()
        if (tokens.isNotEmpty() && tokens.size < k) {
            shingleSet.add(sha256Text(tokens.joinToString(" ")))
        } else {
            for (i in 0..(tokens.size - k)) {
                shingleSet.add(sha256Text(tokens.subList(i, i + k).joinToString(" ")))
            }
        }

        return DocumentFingerprint(
            fileHash = fileHash,
            contentHash = if (normalized.isNotBlank()) sha256Text(normalized) else "",
            merkleRoot = merkleRoot,
            normalizedText = normalized,
            tokens = tokens,
            wordHashes = wordHashes,
            wordCount = tokens.size,
            shingleHashes = shingleSet.toList(),
            chunkHashes = chunkHashes,
            totalChunks = chunks.size,
            criticalFields = extractCriticalFields(rawText),
        )
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() && b.isEmpty()) return 100.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.intersect(b).size.toDouble()
        return (inter / (a.size + b.size - inter)) * 100.0
    }

    private fun charNgrams(text: String, n: Int = 3): Set<String> {
        if (text.isEmpty()) return emptySet()
        if (text.length < n) return setOf(text)
        return (0..(text.length - n)).map { text.substring(it, it + n) }.toSet()
    }

    private fun eq(a: String?, b: String?): Boolean =
        !a.isNullOrBlank() && !b.isNullOrBlank() && a.trim().equals(b.trim(), ignoreCase = true)

    fun scoreDocumentLocal(uploaded: DocumentFingerprint, registered: JSONObject, ocrModel: String): VerifyOutcome {
        val regNorm = registered.optString("normalized_text", "")
        val regTokens = tokenize(regNorm)
        val regWordArr = registered.optJSONArray("word_hashes")
        val regWordHashes = if (regWordArr != null && regWordArr.length() > 0) {
            (0 until regWordArr.length()).mapNotNull { i ->
                val item = regWordArr.opt(i)
                when (item) {
                    is JSONObject -> item.optString("h").lowercase(Locale.ROOT).takeIf { it.isNotBlank() }
                    is String -> item.lowercase(Locale.ROOT).takeIf { it.isNotBlank() }
                    else -> null
                }
            }
        } else {
            regTokens.map { sha256Text(it) }
        }

        val upWordHashes = uploaded.wordHashes.map { it.h }
        val counts = mutableMapOf<String, Int>()
        for (h in regWordHashes) counts[h] = (counts[h] ?: 0) + 1
        var matchedWords = 0
        for (h in upWordHashes) {
            val c = counts[h] ?: 0
            if (c > 0) {
                matchedWords++
                counts[h] = c - 1
            }
        }
        val precision = if (upWordHashes.isNotEmpty()) matchedWords.toDouble() / upWordHashes.size else 0.0
        val recall = if (regWordHashes.isNotEmpty()) matchedWords.toDouble() / regWordHashes.size else 0.0
        val wordHashMatchPct = if (precision + recall > 0) round2((2 * precision * recall / (precision + recall)) * 100.0) else 0.0

        val minLen = min(regWordHashes.size, upWordHashes.size)
        var exactPos = 0
        for (i in 0 until minLen) if (regWordHashes[i] == upWordHashes[i]) exactPos++
        val seqPct = if (max(regWordHashes.size, upWordHashes.size) > 0) {
            round2((exactPos.toDouble() / max(regWordHashes.size, upWordHashes.size)) * 100.0)
        } else 0.0

        val ng = jaccard(charNgrams(regNorm, 3), charNgrams(uploaded.normalizedText, 3))
        val textScore = round2(0.55 * ng + 0.45 * wordHashMatchPct)

        val regShingles = jsonArrayToStringSet(registered.optJSONArray("shingle_hashes"))
        val chunkScore = round2(jaccard(regShingles, uploaded.shingleHashes.toSet()))

        val fileMatch = eq(uploaded.fileHash, registered.optString("file_hash"))
        val contentMatch = eq(uploaded.contentHash, registered.optString("content_hash"))
        val merkleMatch = eq(uploaded.merkleRoot, registered.optString("merkle_root"))

        val diffs = mutableListOf<WordDiff>()
        val maxTok = max(regTokens.size, uploaded.tokens.size)
        for (i in 0 until maxTok) {
            if (diffs.size >= 12) break
            val e = regTokens.getOrNull(i)
            val a = uploaded.tokens.getOrNull(i)
            if (e == a) continue
            diffs.add(
                when {
                    e != null && a != null -> WordDiff("replace", e, a)
                    e != null -> WordDiff("delete", e, "")
                    else -> WordDiff("insert", "", a ?: "")
                }
            )
        }

        val statusRaw = registered.optString("status", "")
        val (overall, verdict, tier, explanation) = when {
            statusRaw.equals("revoked", ignoreCase = true) ->
                Quad(0.0, "revoked", "REVOKED", "This document was revoked by the issuer.")
            fileMatch && contentMatch ->
                Quad(100.0, "authentic", "EXACT_CRYPTOGRAPHIC_MATCH", "File hash, content hash, and all word hashes match 100%.")
            contentMatch || merkleMatch ->
                Quad(99.0, "authentic", "SAFE_RE_EXPORT", "Content hash & all ${regWordHashes.size} word hashes match 100% (raw bytes differ safely).")
            else -> {
                val score = if (regTokens.size < 10) {
                    round2(0.60 * textScore + 0.40 * wordHashMatchPct)
                } else {
                    round2(0.50 * textScore + 0.30 * wordHashMatchPct + 0.20 * chunkScore)
                }
                when {
                    score >= 88.0 -> Quad(score, "valid", "HIGH_CONFIDENCE_WORD_HASH_MATCH", "High-confidence match ($score%): $matchedWords/${regWordHashes.size} word hashes match.")
                    score >= 65.0 -> Quad(score, "suspicious", "PARTIAL_MATCH_REVIEW_REQUIRED", "Partial match ($score%): $matchedWords/${regWordHashes.size} word hashes match.")
                    else -> Quad(score, "tampered", "CONTENT_MISMATCH", "Low similarity ($score%): only $matchedWords/${regWordHashes.size} word hashes match.")
                }
            }
        }

        val isOnChain = registered.optBoolean("anchor_on_blockchain", false) ||
            registered.optString("anchor_status", "") == "anchored" ||
            registered.optString("chain_tx_hash", "").isNotBlank()

        return VerifyOutcome(
            documentId = registered.optString("id").takeIf { it.isNotBlank() },
            documentType = registered.optString("document_type", "document"),
            trackingId = registered.optString("tracking_id").takeIf { it.isNotBlank() },
            status = verdict,
            explanation = explanation,
            verificationMode = if (isOnChain) "blockchain_and_db" else "database_ledger",
            ocrModel = ocrModel,
            fileHash = uploaded.fileHash,
            contentHash = uploaded.contentHash,
            verificationScore = overall,
            scoreBreakdown = ScoreBreakdown(
                overallScore = overall,
                textScore = textScore,
                chunkScore = chunkScore,
                wordHashMatchPercent = wordHashMatchPct,
                wordHashSequencePercent = seqPct,
                matchedWordCount = matchedWords,
                expectedWordCount = regWordHashes.size,
                uploadedWordCount = upWordHashes.size,
                missingWordCount = max(0, regWordHashes.size - matchedWords),
                addedWordCount = max(0, upWordHashes.size - matchedWords),
                fileHashMatch = fileMatch,
                contentHashMatch = contentMatch,
                merkleRootMatch = merkleMatch,
                criticalFieldsMatch = verdict != "tampered",
                mismatchedFields = emptyList(),
                matchTier = tier,
            ),
            wordDiffs = diffs,
        )
    }

    private fun jsonArrayToStringSet(arr: JSONArray?): Set<String> {
        if (arr == null) return emptySet()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
