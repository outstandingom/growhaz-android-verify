package com.growhaz.verify.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.growhaz.verify.data.AppSettings
import com.growhaz.verify.data.OcrEngine
import com.growhaz.verify.data.SupabaseService
import com.growhaz.verify.data.VerifyOutcome
import com.growhaz.verify.ui.components.QrScannerDialog
import com.growhaz.verify.ui.theme.GhAmber
import com.growhaz.verify.ui.theme.GhAmberBg
import com.growhaz.verify.ui.theme.GhBody
import com.growhaz.verify.ui.theme.GhBorder
import com.growhaz.verify.ui.theme.GhEmerald
import com.growhaz.verify.ui.theme.GhEmeraldBg
import com.growhaz.verify.ui.theme.GhIceBg
import com.growhaz.verify.ui.theme.GhMuted
import com.growhaz.verify.ui.theme.GhNavy
import com.growhaz.verify.ui.theme.GhPink
import com.growhaz.verify.ui.theme.GhRed
import com.growhaz.verify.ui.theme.GhRedBg
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun VerifyScreen(
    settings: AppSettings,
    supabase: SupabaseService,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var trackingId by remember { mutableStateOf("") }
    var showQr by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<VerifyOutcome?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    fun getFileNameAndMime(uri: Uri): Pair<String, String> {
        var name = "document"
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
        }
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        return name to mime
    }

    fun runVerify(uri: Uri, name: String, mime: String) {
        busy = true
        outcome = null
        errorMsg = null
        scope.launch {
            runCatching {
                statusText = "Extracting text (${if (settings.ocrMode == AppSettings.OCR_MODE_SELF_HOSTED && settings.ocrUrl.isNotBlank()) "Self-Hosted + ML Kit" else "On-Device ML Kit"})..."
                val (bytes, ocr) = OcrEngine.extractFromUri(context, uri, name, mime, settings)
                statusText = "Matching file hash, content hash & word hashes..."
                outcome = supabase.verifyDocument(
                    fileName = name,
                    fileBytes = bytes,
                    extractedText = ocr.text,
                    ocrModel = ocr.model,
                    trackingId = trackingId,
                )
            }.onFailure { err ->
                errorMsg = err.message ?: "Verification failed."
            }
            statusText = ""
            busy = false
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (n, m) = getFileNameAndMime(uri)
            runVerify(uri, n, m)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        val file = pendingCameraFile
        if (ok && uri != null && file != null) {
            runVerify(uri, file.name, "image/jpeg")
        }
    }

    val cameraPermForDoc = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val dir = File(context.cacheDir, "scans").apply { mkdirs() }
            val f = File(dir, "verify_${System.currentTimeMillis()}.jpg")
            val u = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            pendingCameraFile = f
            pendingCameraUri = u
            cameraLauncher.launch(u)
        } else {
            errorMsg = "Camera permission is required to capture documents."
        }
    }

    val cameraPermForQr = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) showQr = true else errorMsg = "Camera permission is required for QR scanning."
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GhIceBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Verify Document", fontSize = 22.sp, fontWeight = FontWeight.Black, color = GhNavy)
        Text(
            "Database-first verification using file hash, content hash, and exact per-word SHA-256 matching. Works with or without blockchain.",
            fontSize = 13.sp,
            color = GhMuted,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            border = BorderStroke(1.dp, GhBorder),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tracking ID / QR Code (Optional)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = trackingId,
                        onValueChange = { trackingId = it },
                        placeholder = { Text("GHZ-20261225-ABCD1234", fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                showQr = true
                            } else {
                                cameraPermForQr.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier
                            .size(50.dp)
                            .background(GhNavy, RoundedCornerShape(10.dp)),
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan QR", tint = Color.White)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        val dir = File(context.cacheDir, "scans").apply { mkdirs() }
                        val f = File(dir, "verify_${System.currentTimeMillis()}.jpg")
                        val u = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                        pendingCameraFile = f
                        pendingCameraUri = u
                        cameraLauncher.launch(u)
                    } else {
                        cameraPermForDoc.launch(Manifest.permission.CAMERA)
                    }
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(50.dp),
            ) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Scan Camera", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }

            OutlinedButton(
                onClick = { fileLauncher.launch(arrayOf("application/pdf", "image/*", "text/*")) },
                enabled = !busy,
                border = BorderStroke(1.5.dp, GhNavy),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = GhNavy),
                modifier = Modifier.weight(1f).height(50.dp),
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Pick File", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        if (busy) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color.White,
                border = BorderStroke(1.dp, GhPink.copy(alpha = 0.4f)),
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = GhPink)
                    Text(statusText.ifBlank { "Verifying..." }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GhNavy)
                }
            }
        }

        errorMsg?.let {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = GhRedBg,
                border = BorderStroke(1.dp, GhRed.copy(alpha = 0.4f)),
            ) {
                Text(it, color = GhRed, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            }
        }

        outcome?.let { res ->
            val isOk = res.status == "authentic" || res.status == "valid"
            val isWarn = res.status == "suspicious"
            val accent = when {
                isOk -> GhEmerald
                isWarn -> GhAmber
                else -> GhRed
            }
            val bg = when {
                isOk -> GhEmeraldBg
                isWarn -> GhAmberBg
                else -> GhRedBg
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = bg,
                border = BorderStroke(1.5.dp, accent),
            ) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            imageVector = when {
                                isOk -> Icons.Outlined.CheckCircle
                                isWarn -> Icons.Outlined.WarningAmber
                                else -> Icons.Outlined.ErrorOutline
                            },
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(28.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(res.status.uppercase(), fontSize = 16.sp, fontWeight = FontWeight.Black, color = GhNavy)
                            Text(
                                if (res.verificationMode == "blockchain_and_db") "Arbitrum One On-Chain + DB" else "Database Ledger Verified",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = GhMuted,
                            )
                        }
                        res.verificationScore?.let { score ->
                            Box(
                                modifier = Modifier
                                    .background(GhNavy, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text("${score.toInt()}%", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }

                    res.verificationScore?.let { score ->
                        LinearProgressIndicator(
                            progress = { (score / 100.0).toFloat().coerceIn(0f, 1f) },
                            color = accent,
                            trackColor = Color.White,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                        )
                    }

                    Text(res.explanation, fontSize = 13.sp, color = GhBody)
                    Text("OCR Engine: ${res.ocrModel}", fontSize = 11.sp, color = GhMuted)

                    res.scoreBreakdown?.let { bd ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            MetricTile(
                                title = "Word-Hash Match",
                                value = "${bd.wordHashMatchPercent}%",
                                sub = "${bd.matchedWordCount}/${bd.expectedWordCount} words",
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                title = "Content Match",
                                value = "${bd.textScore}%",
                                sub = "Order: ${bd.wordHashSequencePercent}%",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            MetricTile(
                                title = "File Hash",
                                value = if (bd.fileHashMatch) "EXACT" else "DIFF",
                                valueColor = if (bd.fileHashMatch) GhEmerald else GhRed,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                title = "Merkle / Content",
                                value = if (bd.contentHashMatch || bd.merkleRootMatch) "EXACT" else "PARTIAL",
                                valueColor = if (bd.contentHashMatch || bd.merkleRootMatch) GhEmerald else GhAmber,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (res.wordDiffs.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, GhRed.copy(alpha = 0.3f)),
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Word Differences (${res.wordDiffs.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhRed)
                                res.wordDiffs.take(8).forEach { d ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("[${d.type.uppercase()}]", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                                        if (d.expected.isNotBlank()) {
                                            Text(d.expected, fontSize = 11.sp, color = GhRed, textDecoration = TextDecoration.LineThrough)
                                        }
                                        if (d.actual.isNotBlank()) {
                                            Text("-> ${d.actual}", fontSize = 11.sp, color = GhEmerald, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQr) {
        QrScannerDialog(
            onScanned = { scannedId ->
                trackingId = scannedId
                showQr = false
            },
            onDismiss = { showQr = false },
        )
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    sub: String? = null,
    valueColor: Color = GhNavy,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color.White,
        border = BorderStroke(1.dp, GhBorder),
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(title.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = GhMuted)
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Black, color = valueColor)
            sub?.let { Text(it, fontSize = 10.sp, color = GhMuted) }
        }
    }
}
