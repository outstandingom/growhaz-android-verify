package com.growhaz.verify.ui.screens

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
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Save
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.growhaz.verify.data.AppSettings
import com.growhaz.verify.data.OcrEngine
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

@Composable
fun SettingsScreen(
    settings: AppSettings,
    userEmail: String,
    onSave: (AppSettings) -> Unit,
    onSignOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var draft by remember(settings) { mutableStateOf(settings) }
    var testing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GhIceBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("OCR & Database Setup", fontSize = 22.sp, fontWeight = FontWeight.Black, color = GhNavy)
        Text("Signed in as $userEmail", fontSize = 12.sp, color = GhMuted)

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            border = BorderStroke(1.dp, GhBorder),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("OCR Extraction Engine", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        AppSettings.OCR_MODE_ON_DEVICE to "On-Device ML Kit",
                        AppSettings.OCR_MODE_SELF_HOSTED to "Self-Hosted + Fallback",
                    ).forEach { (mode, label) ->
                        val active = draft.ocrMode == mode
                        Button(
                            onClick = { draft = draft.copy(ocrMode = mode) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) GhNavy else Color(0xFFF4F7FA),
                                contentColor = if (active) Color.White else GhNavy,
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                OutlinedTextField(
                    value = draft.ocrUrl,
                    onValueChange = { draft = draft.copy(ocrUrl = it) },
                    label = { Text("Self-Hosted OCR URL") },
                    placeholder = { Text("http://192.168.1.100:8000/ocr") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = draft.ocrModel,
                    onValueChange = { draft = draft.copy(ocrModel = it) },
                    label = { Text("OCR Model Name") },
                    placeholder = { Text("ocr-1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = draft.ocrApiKey,
                    onValueChange = { draft = draft.copy(ocrApiKey = it) },
                    label = { Text("API Key / Bearer Token (Optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Request Format", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("AUTO", "MULTIPART", "OPENAI").forEach { fmt ->
                        val active = draft.ocrFormat == fmt
                        Button(
                            onClick = { draft = draft.copy(ocrFormat = fmt) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) GhNavy else Color(0xFFF4F7FA),
                                contentColor = if (active) Color.White else GhNavy,
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(fmt, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            border = BorderStroke(1.dp, GhBorder),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Default: Anchor on Blockchain", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                    Text("OFF = Database-first mode (recommended).", fontSize = 11.sp, color = GhMuted)
                }
                Switch(
                    checked = draft.defaultAnchorOnBlockchain,
                    onCheckedChange = { draft = draft.copy(defaultAnchorOnBlockchain = it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = GhPink),
                )
            }
        }

        feedback?.let { (ok, msg) ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = if (ok) GhEmeraldBg else GhRedBg,
                border = BorderStroke(1.dp, if (ok) GhEmerald else GhRed),
            ) {
                Text(msg, fontSize = 12.sp, color = if (ok) Color(0xFF065F46) else GhRed, modifier = Modifier.padding(12.dp))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    testing = true
                    feedback = null
                    scope.launch {
                        feedback = OcrEngine.testSelfHostedConnection(draft)
                        testing = false
                    }
                },
                enabled = !testing,
                border = BorderStroke(1.5.dp, GhNavy),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = GhNavy),
                modifier = Modifier.weight(1f).height(50.dp),
            ) {
                if (testing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = GhNavy)
                } else {
                    Icon(Icons.Outlined.Power, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Text("  Test OCR", fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = {
                    onSave(draft)
                    feedback = true to "Settings saved locally on device."
                },
                colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(50.dp),
            ) {
                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Save", fontWeight = FontWeight.Bold)
            }
        }

        OutlinedButton(
            onClick = onSignOut,
            border = BorderStroke(1.dp, GhRed.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = GhRedBg, contentColor = GhRed),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  Sign Out", fontWeight = FontWeight.Bold)
        }
    }
}
