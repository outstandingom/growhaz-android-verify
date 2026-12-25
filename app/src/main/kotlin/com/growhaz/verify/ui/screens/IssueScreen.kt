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
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.growhaz.verify.data.AppSettings
import com.growhaz.verify.data.DocumentFingerprint
import com.growhaz.verify.data.HashEngine
import com.growhaz.verify.data.OcrEngine
import com.growhaz.verify.data.SupabaseService
import com.growhaz.verify.data.VerifyOutcome
import com.growhaz.verify.ui.theme.GhBorder
import com.growhaz.verify.ui.theme.GhEmerald
import com.growhaz.verify.ui.theme.GhEmeraldBg
import com.growhaz.verify.ui.theme.GhIceBg
import com.growhaz.verify.ui.theme.GhMuted
import com.growhaz.verify.ui.theme.GhNavy
import com.growhaz.verify.ui.theme.GhPink
import com.growhaz.verify.ui.theme.GhRed
import com.growhaz.verify.ui.theme.GhRedBg
import com.growhaz.verify.ui.theme.GhSoftIce
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun IssueScreen(
    settings: AppSettings,
    supabase: SupabaseService,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var fileName by remember { mutableStateOf("") }
    var fileBytes by remember { mutableStateOf<ByteArray?>(null) }
    var extractedText by remember { mutableStateOf("") }
    var ocrModel by remember { mutableStateOf("") }
    var fingerprint by remember { mutableStateOf<DocumentFingerprint?>(null) }
    var anchorOnChain by remember { mutableStateOf(settings.defaultAnchorOnBlockchain) }
    var anchorProcess by remember { mutableStateOf(settings.defaultAnchorProcess) }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var issued by remember { mutableStateOf<VerifyOutcome?>(null) }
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

    fun extract(uri: Uri, name: String, mime: String) {
        busy = true
        issued = null
        errorMsg = null
        fileName = name
        scope.launch {
            runCatching {
                statusText = "Extracting content & computing word hashes..."
                val (bytes, ocr) = OcrEngine.extractFromUri(context, uri, name, mime, settings)
                fileBytes = bytes
                extractedText = ocr.text
                ocrModel = ocr.model
                fingerprint = HashEngine.buildFingerprint(ocr.text, bytes)
            }.onFailure { err ->
                errorMsg = err.message ?: "Extraction failed."
            }
            statusText = ""
            busy = false
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (n, m) = getFileNameAndMime(uri)
            extract(uri, n, m)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        val file = pendingCameraFile
        if (ok && uri != null && file != null) {
            extract(uri, file.name, "image/jpeg")
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val dir = File(context.cacheDir, "scans").apply { mkdirs() }
            val f = File(dir, "issue_${System.currentTimeMillis()}.jpg")
            val u = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            pendingCameraFile = f
            pendingCameraUri = u
            cameraLauncher.launch(u)
        } else {
            errorMsg = "Camera permission is required."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GhIceBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Issue Document", fontSize = 22.sp, fontWeight = FontWeight.Black, color = GhNavy)
        Text(
            "Scan or upload a document, preview its extracted text and SHA-256 word hashes, and save to the GrowHaz Database Ledger. Blockchain anchoring is optional.",
            fontSize = 13.sp,
            color = GhMuted,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        val dir = File(context.cacheDir, "scans").apply { mkdirs() }
                        val f = File(dir, "issue_${System.currentTimeMillis()}.jpg")
                        val u = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                        pendingCameraFile = f
                        pendingCameraUri = u
                        cameraLauncher.launch(u)
                    } else {
                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                enabled = !busy,
                border = BorderStroke(1.5.dp, GhNavy),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = GhNavy),
                modifier = Modifier.weight(1f).height(50.dp),
            ) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Camera", fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = GhPink)
                    Text(statusText.ifBlank { "Working..." }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GhNavy)
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            border = BorderStroke(1.dp, GhBorder),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Extracted Content (Editable Preview)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                OutlinedTextField(
                    value = extractedText,
                    onValueChange = {
                        extractedText = it
                        val b = fileBytes ?: it.toByteArray(Charsets.UTF_8)
                        fingerprint = if (it.isNotBlank()) HashEngine.buildFingerprint(it, b) else null
                    },
                    placeholder = { Text("OCR text appears here after scanning, or paste text...") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )

                fingerprint?.let { fp ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        HashStatBox("Words Hashed", "${fp.wordCount}", Modifier.weight(1f))
                        HashStatBox("Merkle Chunks", "${fp.totalChunks}", Modifier.weight(1f))
                    }
                    HashLine("File SHA-256", fp.fileHash)
                    HashLine("Content SHA-256", fp.contentHash)
                    HashLine("Merkle Root", fp.merkleRoot)
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            border = BorderStroke(1.dp, GhBorder),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Anchor Hash on Blockchain (Optional)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                        Text("OFF = instant Database Ledger storage with word-hash verification.", fontSize = 11.sp, color = GhMuted)
                    }
                    Switch(
                        checked = anchorOnChain,
                        onCheckedChange = {
                            anchorOnChain = it
                            if (!it) anchorProcess = false
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = GhPink),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Track Process Steps On-Chain (Optional)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (anchorOnChain) GhNavy else GhMuted)
                        Text("Available when blockchain anchoring is enabled.", fontSize = 11.sp, color = GhMuted)
                    }
                    Switch(
                        checked = anchorProcess,
                        enabled = anchorOnChain,
                        onCheckedChange = { anchorProcess = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = GhNavy),
                    )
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

        Button(
            onClick = {
                if (extractedText.isBlank()) {
                    errorMsg = "Scan or enter document text first."
                    return@Button
                }
                busy = true
                errorMsg = null
                statusText = "Saving word hashes & Merkle root to database..."
                scope.launch {
                    runCatching {
                        val b = fileBytes ?: extractedText.toByteArray(Charsets.UTF_8)
                        issued = supabase.issueDocument(
                            fileName = fileName.ifBlank { "manual-${System.currentTimeMillis()}.txt" },
                            fileBytes = b,
                            extractedText = extractedText.trim(),
                            ocrModel = ocrModel.ifBlank { "manual-input" },
                            anchorOnBlockchain = anchorOnChain,
                            anchorProcessOnBlockchain = anchorOnChain && anchorProcess,
                        )
                    }.onFailure { err ->
                        errorMsg = err.message ?: "Issue failed."
                    }
                    statusText = ""
                    busy = false
                }
            },
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = GhPink),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(Icons.Outlined.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                if (anchorOnChain) "  Issue & Queue Blockchain Anchor" else "  Issue to Database Ledger",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }

        issued?.let { res ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = GhEmeraldBg,
                border = BorderStroke(1.5.dp, GhEmerald),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = GhEmerald)
                        Text("Document Issued", fontWeight = FontWeight.Black, fontSize = 15.sp, color = Color(0xFF065F46))
                    }
                    Text(res.explanation, fontSize = 12.sp, color = Color(0xFF065F46))
                    res.trackingId?.let { tid ->
                        Surface(shape = RoundedCornerShape(8.dp), color = Color.White, border = BorderStroke(1.dp, GhBorder)) {
                            Text(
                                tid,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = GhNavy,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HashStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp), color = GhSoftIce, border = BorderStroke(1.dp, GhBorder)) {
        Column(Modifier.padding(8.dp)) {
            Text(label.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = GhMuted)
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.Black, color = GhNavy)
        }
    }
}

@Composable
private fun HashLine(label: String, value: String) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = GhSoftIce, border = BorderStroke(1.dp, GhBorder)) {
        Column(Modifier.padding(8.dp)) {
            Text(label.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = GhMuted)
            Text(value, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
