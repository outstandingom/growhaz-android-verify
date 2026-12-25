package com.growhaz.verify.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

data class OcrOutput(
    val text: String,
    val model: String,
)

/**
 * Dual-mode Native OCR Engine:
 *  1. Self-Hosted OCR Server (multipart/form-data OR OpenAI-compatible /chat/completions vision)
 *  2. On-Device Google ML Kit OCR (English/Latin + Hindi Devanagari) — works 100% offline!
 * Supports Camera photos, gallery images, PDFs (rendered via Android PdfRenderer), and plain text files.
 */
object OcrEngine {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val DEVANAGARI_RE = Regex("[\\u0900-\\u097F]")

    suspend fun extractFromBytes(
        context: Context,
        fileBytes: ByteArray,
        fileName: String,
        mimeType: String,
        settings: AppSettings,
    ): OcrOutput = withContext(Dispatchers.IO) {
        val lowerName = fileName.lowercase()
        val lowerMime = mimeType.lowercase()

        // Plain-text files bypass OCR completely
        if (lowerMime.startsWith("text/") ||
            lowerName.endsWith(".txt") || lowerName.endsWith(".md") ||
            lowerName.endsWith(".csv") || lowerName.endsWith(".json")
        ) {
            return@withContext OcrOutput(fileBytes.toString(Charsets.UTF_8).trim(), "on-device-text")
        }

        // Convert PDFs into Bitmap pages (up to first 5 pages) or decode image directly
        val pageBitmaps: List<Bitmap> = if (lowerMime.contains("pdf") || lowerName.endsWith(".pdf")) {
            renderPdfPages(context, fileBytes, maxPages = 5)
        } else {
            val bmp = BitmapFactory.decodeByteArray(fileBytes, 0, fileBytes.size)
                ?: throw IllegalArgumentException("Could not decode image file: $fileName")
            listOf(bmp)
        }

        if (pageBitmaps.isEmpty()) {
            throw IllegalArgumentException("No readable pages found in $fileName")
        }

        // 1) Try Self-Hosted OCR first if enabled & URL configured
        val useSelfHosted = settings.ocrMode == AppSettings.OCR_MODE_SELF_HOSTED && settings.ocrUrl.isNotBlank()
        if (useSelfHosted) {
            try {
                val pagesText = pageBitmaps.mapIndexed { idx, bmp ->
                    val pngBytes = bitmapToPngBytes(bmp)
                    callSelfHostedOcr(pngBytes, "page_${idx + 1}.png", settings)
                }.filter { it.isNotBlank() }

                val combined = pagesText.joinToString("\n").trim()
                if (combined.isNotBlank()) {
                    return@withContext OcrOutput(combined, "self-hosted:${settings.ocrModel.ifBlank { "ocr-1" }}")
                }
            } catch (_: Exception) {
                // Gracefully fall back to on-device ML Kit OCR so scanning never stalls
            }
        }

        // 2) On-Device Native ML Kit OCR (Latin + automatic Hindi Devanagari pass)
        val combined = pageBitmaps.map { bmp -> runMlKitOnBitmap(bmp) }.joinToString("\n").trim()
        if (combined.isBlank()) {
            throw IllegalStateException("No readable text detected in this document.")
        }
        val tag = if (DEVANAGARI_RE.containsMatchIn(combined)) "mlkit-on-device:latin+hi" else "mlkit-on-device:latin"
        OcrOutput(combined, tag)
    }

    suspend fun extractFromUri(
        context: Context,
        uri: Uri,
        fileName: String,
        mimeType: String,
        settings: AppSettings,
    ): Pair<ByteArray, OcrOutput> = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("Unable to read selected file.")
        val output = extractFromBytes(context, bytes, fileName, mimeType, settings)
        bytes to output
    }

    private fun renderPdfPages(context: Context, pdfBytes: ByteArray, maxPages: Int): List<Bitmap> {
        val tempFile = File.createTempFile("ghz_pdf_", ".pdf", context.cacheDir)
        tempFile.writeBytes(pdfBytes)
        val out = mutableListOf<Bitmap>()
        try {
            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = minOf(renderer.pageCount, maxPages)
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val scale = 2.0f
                            val w = (page.width * scale).toInt().coerceIn(400, 2200)
                            val h = (page.height * scale).toInt().coerceIn(400, 2800)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            out.add(bmp)
                        }
                    }
                }
            }
        } finally {
            tempFile.delete()
        }
        return out
    }

    private fun bitmapToPngBytes(bitmap: Bitmap): ByteArray {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 92, stream)
        return stream.toByteArray()
    }

    private suspend fun runMlKitOnBitmap(bitmap: Bitmap): String {
        val image = InputImage.fromBitmap(bitmap, 0)
        val latinRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val latinText = try {
            latinRecognizer.process(image).await().text.orEmpty().trim()
        } finally {
            latinRecognizer.close()
        }

        // Run Devanagari recognizer when Latin output is sparse or contains Devanagari hints
        if (latinText.length < 25 || DEVANAGARI_RE.containsMatchIn(latinText)) {
            val devRecognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            val devText = try {
                devRecognizer.process(image).await().text.orEmpty().trim()
            } finally {
                devRecognizer.close()
            }
            if (devText.length > latinText.length || DEVANAGARI_RE.containsMatchIn(devText)) {
                return devText
            }
        }
        return latinText
    }

    private fun callSelfHostedOcr(imageBytes: ByteArray, fileName: String, settings: AppSettings): String {
        val url = settings.ocrUrl.trim()
        val model = settings.ocrModel.trim().ifBlank { "ocr-1" }
        val useOpenAi = settings.ocrFormat == "OPENAI" ||
            (settings.ocrFormat == "AUTO" && url.trimEnd('/').endsWith("/chat/completions"))

        val reqBuilder = Request.Builder().url(url)
        if (settings.ocrApiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer ${settings.ocrApiKey.trim()}")
        }

        if (useOpenAi) {
            val b64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
            val payload = JSONObject().apply {
                put("model", model)
                put("temperature", 0)
                put(
                    "messages",
                    JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put(
                                "content",
                                JSONArray()
                                    .put(
                                        JSONObject()
                                            .put("type", "text")
                                            .put("text", "Extract ALL readable text verbatim from this document image.")
                                    )
                                    .put(
                                        JSONObject()
                                            .put("type", "image_url")
                                            .put("image_url", JSONObject().put("url", "data:image/png;base64,$b64"))
                                    )
                            )
                        }
                    )
                )
            }
            reqBuilder.post(payload.toString().toRequestBody("application/json".toMediaType()))
        } else {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", model)
                .addFormDataPart("file", fileName, imageBytes.toRequestBody("image/png".toMediaType()))
                .build()
            reqBuilder.post(body)
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val bodyStr = resp.body?.string().orEmpty()
            val ctype = resp.header("Content-Type").orEmpty().lowercase()
            return if ("json" in ctype) {
                val json = JSONObject(bodyStr)
                val choicesText = json.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "")
                listOf(
                    choicesText,
                    json.optString("text"),
                    json.optString("markdown"),
                    json.optString("content"),
                    json.optString("result"),
                    json.optJSONObject("data")?.optString("text"),
                ).firstOrNull { !it.isNullOrBlank() }.orEmpty().trim()
            } else {
                bodyStr.trim()
            }
        }
    }

    suspend fun testSelfHostedConnection(settings: AppSettings): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val url = settings.ocrUrl.trim()
        if (url.isBlank()) return@withContext false to "Enter your self-hosted OCR endpoint URL first."
        try {
            val base = url.replace(Regex("/(ocr|v1/chat/completions|chat/completions)/?$", RegexOption.IGNORE_CASE), "")
            val req = Request.Builder().url("$base/health").get().apply {
                if (settings.ocrApiKey.isNotBlank()) addHeader("Authorization", "Bearer ${settings.ocrApiKey.trim()}")
            }.build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) return@withContext true to "Connected (HTTP ${resp.code}) at $base/health"
            }
            val direct = Request.Builder().url(url).method("OPTIONS", null).build()
            client.newCall(direct).execute().use { resp ->
                if (resp.code in listOf(200, 204, 405)) {
                    return@withContext true to "Endpoint reachable (HTTP ${resp.code})"
                }
                return@withContext false to "Server responded with HTTP ${resp.code}"
            }
        } catch (e: Exception) {
            false to (e.message ?: "Could not reach OCR server.")
        }
    }
}
