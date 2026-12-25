package com.growhaz.verify.data

data class WordHash(
    val i: Int,
    val h: String,
)

data class ChunkHash(
    val index: Int,
    val hash: String,
)

data class CriticalFields(
    val namedFields: Map<String, String>,
    val emails: List<String>,
    val dates: List<String>,
    val codes: List<String>,
    val numbers: List<String>,
)

data class DocumentFingerprint(
    val fileHash: String,
    val contentHash: String,
    val merkleRoot: String,
    val normalizedText: String,
    val tokens: List<String>,
    val wordHashes: List<WordHash>,
    val wordCount: Int,
    val shingleHashes: List<String>,
    val chunkHashes: List<ChunkHash>,
    val totalChunks: Int,
    val criticalFields: CriticalFields,
)

data class WordDiff(
    val type: String,
    val expected: String,
    val actual: String,
)

data class ScoreBreakdown(
    val overallScore: Double,
    val textScore: Double,
    val chunkScore: Double,
    val wordHashMatchPercent: Double,
    val wordHashSequencePercent: Double,
    val matchedWordCount: Int,
    val expectedWordCount: Int,
    val uploadedWordCount: Int,
    val missingWordCount: Int,
    val addedWordCount: Int,
    val fileHashMatch: Boolean,
    val contentHashMatch: Boolean,
    val merkleRootMatch: Boolean,
    val criticalFieldsMatch: Boolean,
    val mismatchedFields: List<String>,
    val matchTier: String,
)

data class VerifyOutcome(
    val documentId: String?,
    val documentType: String,
    val trackingId: String?,
    val status: String,
    val explanation: String,
    val verificationMode: String,
    val ocrModel: String,
    val fileHash: String,
    val contentHash: String,
    val verificationScore: Double?,
    val scoreBreakdown: ScoreBreakdown?,
    val wordDiffs: List<WordDiff>,
)

data class HistoryDoc(
    val id: String,
    val documentName: String,
    val trackingId: String,
    val status: String,
    val wordCount: Int,
    val anchorOnBlockchain: Boolean,
    val ocrModel: String,
)

data class HistoryLog(
    val id: String,
    val documentName: String,
    val status: String,
    val verificationScore: Double,
)

data class UserProfileInfo(
    val id: String,
    val userId: String,
    val fullName: String,
    val email: String,
    val phone: String,
)

data class SecurityReportItem(
    val id: String,
    val websiteUrl: String,
    val scanType: String,
    val riskLevel: String,
    val vulnerabilitiesFound: Int,
    val scannedAt: String,
    val reportStatus: String,
    val reportUrl: String?,
    val summaryFindings: List<String>,
)

data class PurchaseItem(
    val id: String,
    val serviceName: String,
    val serviceType: String,
    val price: Double,
    val status: String,
    val purchasedAt: String,
)

data class ProfileBundle(
    val profile: UserProfileInfo,
    val reports: List<SecurityReportItem>,
    val documents: List<HistoryDoc>,
    val logs: List<HistoryLog>,
    val purchases: List<PurchaseItem>,
)

