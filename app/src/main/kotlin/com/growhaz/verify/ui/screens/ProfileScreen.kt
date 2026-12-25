package com.growhaz.verify.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.growhaz.verify.data.ProfileBundle
import com.growhaz.verify.data.SecurityReportItem
import com.growhaz.verify.data.SupabaseService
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
import com.growhaz.verify.ui.theme.GhSoftIce
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ProfileScreen(
    supabase: SupabaseService,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var bundle by remember { mutableStateOf<ProfileBundle?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var subTab by remember { mutableIntStateOf(0) } // 0=Reports, 1=Documents, 2=Services
    var selectedReport by remember { mutableStateOf<SecurityReportItem?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf("") }
    var editPhone by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    fun load() {
        loading = true
        errorMsg = null
        scope.launch {
            runCatching {
                bundle = supabase.fetchProfileBundle()
            }.onFailure { err ->
                errorMsg = err.message ?: "Failed to load profile & reports."
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        load()
    }

    if (showEditDialog && bundle != null) {
        AlertDialog(
            onDismissRequest = { if (!saving) showEditDialog = false },
            containerColor = Color.White,
            title = { Text("Edit Profile", fontWeight = FontWeight.Black, color = GhNavy, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = editPhone,
                        onValueChange = { editPhone = it },
                        label = { Text("Phone Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                    onClick = {
                        val current = bundle ?: return@Button
                        saving = true
                        scope.launch {
                            val ok = supabase.updateProfile(current.profile.id, editName, editPhone)
                            if (ok) {
                                bundle = current.copy(
                                    profile = current.profile.copy(
                                        fullName = editName.trim().ifBlank { current.profile.fullName },
                                        phone = editPhone.trim(),
                                    )
                                )
                            }
                            saving = false
                            showEditDialog = false
                        }
                    },
                ) {
                    Text(if (saving) "Saving..." else "Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }, enabled = !saving) {
                    Text("Cancel", color = GhNavy)
                }
            },
        )
    }

    selectedReport?.let { rep ->
        AlertDialog(
            onDismissRequest = { selectedReport = null },
            containerColor = Color.White,
            title = {
                Text(rep.websiteUrl, fontSize = 15.sp, fontWeight = FontWeight.Black, color = GhNavy, maxLines = 2)
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Scan Type: ${rep.scanType}", fontSize = 12.sp, color = GhBody)
                    Text("Risk Level: ${rep.riskLevel.uppercase(Locale.ROOT)}  |  Issues: ${rep.vulnerabilitiesFound}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = riskColor(rep.riskLevel))
                    if (rep.scannedAt.isNotBlank()) {
                        Text("Scanned: ${rep.scannedAt.take(19).replace("T", " ")}", fontSize = 11.sp, color = GhMuted)
                    }
                    if (rep.summaryFindings.isNotEmpty()) {
                        Text("Key Findings", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                        rep.summaryFindings.forEach { f ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = GhSoftIce,
                            ) {
                                Text("• $f", fontSize = 11.sp, color = GhBody, modifier = Modifier.padding(8.dp))
                            }
                        }
                    } else {
                        Text("No detailed finding summaries stored in report_data.", fontSize = 11.sp, color = GhMuted)
                    }
                }
            },
            confirmButton = {
                if (!rep.reportUrl.isNullOrBlank()) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                        onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rep.reportUrl))) }
                        },
                    ) {
                        Text("Open Report", fontWeight = FontWeight.Bold)
                    }
                } else {
                    TextButton(onClick = { selectedReport = null }) {
                        Text("Close", color = GhNavy, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                if (!rep.reportUrl.isNullOrBlank()) {
                    TextButton(onClick = { selectedReport = null }) { Text("Close", color = GhNavy) }
                }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(GhIceBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Profile & Reports", fontSize = 20.sp, fontWeight = FontWeight.Black, color = GhNavy, modifier = Modifier.weight(1f))
                IconButton(onClick = { load() }, enabled = !loading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = GhNavy)
                }
            }
        }

        if (loading && bundle == null) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = GhPink)
                }
            }
        } else if (errorMsg != null && bundle == null) {
            item(key = "error") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = GhRedBg,
                    border = BorderStroke(1.dp, GhRed),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(errorMsg.orEmpty(), color = GhRed, fontSize = 12.sp)
                        Button(onClick = { load() }, colors = ButtonDefaults.buttonColors(containerColor = GhNavy)) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        bundle?.let { b ->
            // Profile Identity Card
            item(key = "profile_card") {
                val initials = b.profile.fullName
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .take(2)
                    .joinToString("") { it.first().uppercaseChar().toString() }
                    .ifBlank { "G" }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, GhBorder),
                ) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier.size(52.dp).background(GhNavy, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(initials, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(b.profile.fullName, fontSize = 16.sp, fontWeight = FontWeight.Black, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(b.profile.email, fontSize = 11.sp, color = GhMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (b.profile.phone.isNotBlank()) {
                                    Text(b.profile.phone, fontSize = 11.sp, color = GhBody)
                                }
                            }
                            IconButton(
                                onClick = {
                                    editName = b.profile.fullName
                                    editPhone = b.profile.phone
                                    showEditDialog = true
                                },
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit Profile", tint = GhPink)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            ProfileStat("Reports", "${b.reports.size}", GhPink, Modifier.weight(1f))
                            ProfileStat("Documents", "${b.documents.size}", GhNavy, Modifier.weight(1f))
                            ProfileStat("Services", "${b.purchases.size}", GhEmerald, Modifier.weight(1f))
                        }

                        OutlinedButton(
                            onClick = onSignOut,
                            border = BorderStroke(1.dp, GhRed.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = GhRedBg, contentColor = GhRed),
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("  Sign Out", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 3 Sub-Tabs
            item(key = "subtabs") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        0 to ("Reports" to Icons.Outlined.Shield),
                        1 to ("Documents" to Icons.Outlined.Description),
                        2 to ("Services" to Icons.Outlined.Inventory2),
                    ).forEach { (idx, pair) ->
                        val (label, icon) = pair
                        val active = subTab == idx
                        Button(
                            onClick = { subTab = idx },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) GhNavy else Color.White,
                                contentColor = if (active) Color.White else GhNavy,
                            ),
                            border = if (active) null else BorderStroke(1.dp, GhBorder),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.weight(1f).height(40.dp),
                        ) {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
                            Text(" $label", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Reports Tab
            if (subTab == 0) {
                if (b.reports.isEmpty()) {
                    item(key = "reports_empty") {
                        EmptyStateCard("No security reports yet. Run a scan on growhaz.in/security-tools to view reports here.")
                    }
                } else {
                    items(b.reports, key = { "rep_${it.id}" }) { rep ->
                        val rColor = riskColor(rep.riskLevel)
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { selectedReport = rep },
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, GhBorder),
                        ) {
                            Row(
                                Modifier.padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(rep.websiteUrl, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${rep.scanType} · ${rep.vulnerabilitiesFound} issues · ${rep.scannedAt.take(10)}",
                                        fontSize = 11.sp,
                                        color = GhMuted,
                                    )
                                }
                                Box(
                                    modifier = Modifier.background(rColor.copy(alpha = 0.14f), RoundedCornerShape(999.dp)).padding(horizontal = 9.dp, vertical = 4.dp),
                                ) {
                                    Text(rep.riskLevel.uppercase(Locale.ROOT), fontSize = 10.sp, fontWeight = FontWeight.Black, color = rColor)
                                }
                            }
                        }
                    }
                }
            }

            // Documents Tab
            if (subTab == 1) {
                if (b.documents.isEmpty() && b.logs.isEmpty()) {
                    item(key = "docs_empty") {
                        EmptyStateCard("No issued documents or verification logs yet.")
                    }
                } else {
                    items(b.documents, key = { "doc_${it.id}" }) { doc ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, GhBorder),
                        ) {
                            Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(doc.documentName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    val stColor = if (doc.status == "verified" || doc.status == "anchored") GhEmerald else GhAmber
                                    Box(
                                        modifier = Modifier.background(stColor.copy(alpha = 0.14f), RoundedCornerShape(999.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                                    ) {
                                        Text(doc.status.uppercase(Locale.ROOT), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = stColor)
                                    }
                                }
                                Text("ID: ${doc.trackingId}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = GhBody)
                                Text("${doc.wordCount} word hashes · ${if (doc.anchorOnBlockchain) "DB + Chain" else "DB-First"}", fontSize = 10.sp, color = GhMuted)
                            }
                        }
                    }
                    if (b.logs.isNotEmpty()) {
                        item(key = "logs_header") {
                            Text("Recent Verifications (${b.logs.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                        }
                        items(b.logs, key = { "log_${it.id}" }) { log ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, GhBorder),
                            ) {
                                Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(log.documentName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Status: ${log.status}", fontSize = 10.sp, color = GhMuted)
                                    }
                                    Text("${log.verificationScore.toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Black, color = GhPink)
                                }
                            }
                        }
                    }
                }
            }

            // Services Tab
            if (subTab == 2) {
                if (b.purchases.isEmpty()) {
                    item(key = "services_empty") {
                        EmptyStateCard("No purchased services found on this account.")
                    }
                } else {
                    items(b.purchases, key = { "pur_${it.id}" }) { p ->
                        val sColor = when (p.status.lowercase(Locale.ROOT)) {
                            "active" -> GhEmerald
                            "expired" -> GhRed
                            else -> GhAmber
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, GhBorder),
                        ) {
                            Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.serviceName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                                    Text("${p.serviceType} · ₹${p.price.toInt()} · ${p.purchasedAt.take(10)}", fontSize = 11.sp, color = GhMuted)
                                }
                                Box(
                                    modifier = Modifier.background(sColor.copy(alpha = 0.14f), RoundedCornerShape(999.dp)).padding(horizontal = 9.dp, vertical = 4.dp),
                                ) {
                                    Text(p.status.uppercase(Locale.ROOT), fontSize = 9.sp, fontWeight = FontWeight.Black, color = sColor)
                                }
                            }
                        }
                    }
                }
            }

            // Subtle external website link
            item(key = "open_web") {
                TextButton(
                    onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.growhaz.in/profile"))) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = GhNavy, modifier = Modifier.size(15.dp))
                    Text("  Open Full Website in Browser", color = GhNavy, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ProfileStat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(10.dp), color = GhSoftIce) {
        Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Black, color = color)
            Text(label.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = GhMuted)
        }
    }
}

@Composable
private fun EmptyStateCard(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        border = BorderStroke(1.dp, GhBorder),
    ) {
        Text(text, fontSize = 12.sp, color = GhMuted, modifier = Modifier.padding(16.dp))
    }
}

private fun riskColor(level: String): Color = when (level.lowercase(Locale.ROOT)) {
    "low", "safe" -> GhEmerald
    "medium", "moderate" -> GhAmber
    "high", "critical" -> GhRed
    else -> GhNavy
}
