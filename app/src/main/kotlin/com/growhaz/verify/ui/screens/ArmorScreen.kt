package com.growhaz.verify.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.core.content.ContextCompat
import com.growhaz.verify.armor.AppArmorScanner
import com.growhaz.verify.armor.AppAuditSummary
import com.growhaz.verify.armor.ArmorStore
import com.growhaz.verify.armor.ArmorVpnService
import com.growhaz.verify.armor.LinkGuardEngine
import com.growhaz.verify.armor.LinkScanResult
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArmorScreen(
    sharedLinkInput: String? = null,
    onSharedLinkConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        ArmorStore.init(context)
    }

    var subTab by remember { mutableIntStateOf(if (!sharedLinkInput.isNullOrBlank()) 1 else 0) }
    var linkUrl by remember { mutableStateOf("") }
    var linkBusy by remember { mutableStateOf(false) }
    var linkResult by remember { mutableStateOf<LinkScanResult?>(null) }

    LaunchedEffect(sharedLinkInput) {
        if (!sharedLinkInput.isNullOrBlank()) {
            subTab = 1
            val extracted = LinkGuardEngine.extractFirstUrl(sharedLinkInput)
            linkUrl = extracted
            onSharedLinkConsumed()
            linkBusy = true
            linkResult = LinkGuardEngine.analyzeLink(extracted)
            linkBusy = false
        }
    }

    val vpnRunning by ArmorStore.vpnRunning.collectAsState()
    val blockTrackers by ArmorStore.blockTrackers.collectAsState()
    val blockedDomains by ArmorStore.blockedDomains.collectAsState()
    val trafficLogs by ArmorStore.trafficLogs.collectAsState()
    val totalQueries by ArmorStore.totalQueries.collectAsState()
    val blockedCount by ArmorStore.blockedCount.collectAsState()

    var manualDomain by remember { mutableStateOf("") }
    var appBusy by remember { mutableStateOf(false) }
    var appSummary by remember { mutableStateOf<AppAuditSummary?>(null) }

    val startVpnService = {
        val intent = Intent(context, ArmorVpnService::class.java).setAction(ArmorVpnService.ACTION_START)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    val vpnPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            startVpnService()
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        val prep = VpnService.prepare(context)
        if (prep != null) vpnPermLauncher.launch(prep) else startVpnService()
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GhIceBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Mobile Armor", fontSize = 22.sp, fontWeight = FontWeight.Black, color = GhNavy)
        Text(
            "Monitor where your phone's data goes, block suspicious domains & trackers, inspect links, and audit installed APKs.",
            fontSize = 13.sp,
            color = GhMuted,
        )

        // 3-pill sub-navigation
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(
                0 to ("Guard & Traffic" to Icons.Outlined.Shield),
                1 to ("Link Check" to Icons.Outlined.Link),
                2 to ("App Scan" to Icons.Outlined.Apps),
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
                    modifier = Modifier.weight(1f).height(42.dp),
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(" $label", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }

        // ─── SUB-TAB 0: DNS GUARD & OUTGOING DATA MONITOR ───
        if (subTab == 0) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = if (vpnRunning) GhNavy else Color.White,
                border = BorderStroke(1.5.dp, if (vpnRunning) GhPink else GhBorder),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(if (vpnRunning) GhEmerald.copy(alpha = 0.2f) else GhSoftIce, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (vpnRunning) Icons.Outlined.GppGood else Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (vpnRunning) GhEmerald else GhNavy,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (vpnRunning) "ARMOR ACTIVE" else "ARMOR PAUSED",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                color = if (vpnRunning) Color.White else GhNavy,
                            )
                            Text(
                                text = if (vpnRunning) "Local DNS guard filtering outgoing domains" else "Tap below to monitor & block suspicious traffic",
                                fontSize = 12.sp,
                                color = if (vpnRunning) Color(0xFFD8E2EB) else GhMuted,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (vpnRunning) Color(0xFF0D2F52) else GhSoftIce,
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text("DOMAINS TRACKED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = if (vpnRunning) Color(0xFFB8C9D9) else GhMuted)
                                Text("$totalQueries", fontSize = 20.sp, fontWeight = FontWeight.Black, color = if (vpnRunning) Color.White else GhNavy)
                            }
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (vpnRunning) Color(0xFF0D2F52) else GhSoftIce,
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text("THREATS BLOCKED", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = if (vpnRunning) Color(0xFFB8C9D9) else GhMuted)
                                Text("$blockedCount", fontSize = 20.sp, fontWeight = FontWeight.Black, color = GhPink)
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (vpnRunning) {
                                val stopIntent = Intent(context, ArmorVpnService::class.java).setAction(ArmorVpnService.ACTION_STOP)
                                context.startService(stopIntent)
                            } else {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    val prep = VpnService.prepare(context)
                                    if (prep != null) vpnPermLauncher.launch(prep) else startVpnService()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (vpnRunning) GhRed else GhPink),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text(
                            if (vpnRunning) "Stop Mobile Armor" else "Activate Mobile Armor",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                }
            }

            // Tracker blocker switch + manual domain block
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(1.dp, GhBorder),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Block Ad & Telemetry Trackers", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                            Text("Automatically stops known spy/tracking SDK domains.", fontSize = 11.sp, color = GhMuted)
                        }
                        Switch(
                            checked = blockTrackers,
                            onCheckedChange = { ArmorStore.setBlockTrackers(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = GhPink),
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manualDomain,
                            onValueChange = { manualDomain = it },
                            placeholder = { Text("Block domain (e.g. bad-site.xyz)", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                if (manualDomain.isNotBlank()) {
                                    ArmorStore.addBlockedDomain(manualDomain)
                                    manualDomain = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GhNavy),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(50.dp),
                        ) {
                            Icon(Icons.Outlined.Block, contentDescription = "Block", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Live outgoing data feed
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Live Outgoing Connections (${trafficLogs.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = GhNavy,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { ArmorStore.clearLogs() }) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear logs", tint = GhMuted)
                }
            }

            if (trafficLogs.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, GhBorder),
                ) {
                    Text(
                        if (vpnRunning) "Waiting for outgoing DNS requests from your apps..." else "Activate Mobile Armor above to see every domain your apps contact.",
                        fontSize = 12.sp,
                        color = GhMuted,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                trafficLogs.take(40).forEach { ev ->
                    val isBlockedNow = ev.blocked || blockedDomains.any { ev.domain == it || ev.domain.endsWith(".$it") }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = if (ev.blocked) GhRedBg else Color.White,
                        border = BorderStroke(1.dp, if (ev.blocked) GhRed.copy(alpha = 0.4f) else GhBorder),
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ev.domain,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = GhNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${timeFmt.format(Date(ev.timestampMs))} | ${ev.category} | ${ev.reason}",
                                    fontSize = 10.sp,
                                    color = if (ev.blocked) GhRed else GhMuted,
                                )
                            }
                            OutlinedButton(
                                onClick = { ArmorStore.toggleBlockDomain(ev.domain) },
                                border = BorderStroke(1.dp, if (isBlockedNow) GhEmerald else GhRed),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (isBlockedNow) GhEmerald else GhRed,
                                ),
                            ) {
                                Text(if (isBlockedNow) "Allow" else "Block", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // ─── SUB-TAB 1: LINK & PHISHING / APK CHECKER ───
        if (subTab == 1) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(1.dp, GhBorder),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Inspect Any Link Before Opening", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                    Text(
                        "Checks for phishing domains, brand impersonation, hidden redirects, raw IP hosts, and suspicious direct APK downloads. You can also Share links from WhatsApp/SMS straight to GrowHaz Verify.",
                        fontSize = 12.sp,
                        color = GhMuted,
                    )
                    OutlinedTextField(
                        value = linkUrl,
                        onValueChange = { linkUrl = it },
                        placeholder = { Text("https://bit.ly/... or suspicious link") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            if (linkUrl.isBlank()) return@Button
                            linkBusy = true
                            linkResult = null
                            scope.launch {
                                linkResult = LinkGuardEngine.analyzeLink(linkUrl)
                                linkBusy = false
                            }
                        },
                        enabled = !linkBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        if (linkBusy) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Text("  Check Link Safety", fontWeight = FontWeight.Bold)
                    }
                }
            }

            linkResult?.let { res ->
                val accent = when (res.verdict) {
                    "SAFE" -> GhEmerald
                    "SUSPICIOUS" -> GhAmber
                    else -> GhRed
                }
                val bg = when (res.verdict) {
                    "SAFE" -> GhEmeraldBg
                    "SUSPICIOUS" -> GhAmberBg
                    else -> GhRedBg
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = bg,
                    border = BorderStroke(1.5.dp, accent),
                ) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                imageVector = if (res.verdict == "SAFE") Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(26.dp),
                            )
                            Text(
                                text = when (res.verdict) {
                                    "DANGEROUS" -> "DANGEROUS — DO NOT OPEN"
                                    "SUSPICIOUS" -> "SUSPICIOUS LINK"
                                    else -> "LOOKS SAFE"
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .background(GhNavy, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text("Risk ${res.riskScore}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Text("Final Destination:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                        Text(res.finalUrl, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = GhBody)

                        res.findings.forEach { f ->
                            Text("• $f", fontSize = 12.sp, color = GhBody)
                        }

                        if (res.verdict != "SAFE") {
                            OutlinedButton(
                                onClick = { ArmorStore.addBlockedDomain(res.finalUrl) },
                                border = BorderStroke(1.5.dp, GhRed),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = GhRed),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("  Block This Domain in Mobile Armor", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // ─── SUB-TAB 2: ANTIVIRUS APP & PERMISSION RISK SCANNER ───
        if (subTab == 2) {
            Button(
                onClick = {
                    appBusy = true
                    scope.launch {
                        appSummary = AppArmorScanner.scanInstalledApps(context)
                        appBusy = false
                    }
                },
                enabled = !appBusy,
                colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (appBusy) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Text("  Scan Installed Apps for Threats", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }

            appSummary?.let { summary ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ArmorStat("Scanned", "${summary.totalScanned}", GhNavy, Modifier.weight(1f))
                    ArmorStat("High Risk", "${summary.highRiskCount}", GhRed, Modifier.weight(1f))
                    ArmorStat("Sideloaded", "${summary.sideloadedCount}", GhAmber, Modifier.weight(1f))
                }

                summary.apps.forEach { app ->
                    val badgeColor = when (app.riskLevel) {
                        "HIGH" -> GhRed
                        "MEDIUM" -> GhAmber
                        else -> GhEmerald
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, if (app.riskLevel == "HIGH") GhRed.copy(alpha = 0.5f) else GhBorder),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.appName, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${app.packageName} · v${app.versionName}", fontSize = 10.sp, color = GhMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Source: ${app.installSource}", fontSize = 10.sp, color = if (app.isSideloaded) GhRed else GhMuted)
                                }
                                Box(
                                    modifier = Modifier
                                        .background(badgeColor.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                ) {
                                    Text("${app.riskLevel} · ${app.riskScore}", color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                }
                            }

                            if (app.riskTags.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    app.riskTags.forEach { tag ->
                                        Box(
                                            modifier = Modifier
                                                .background(GhSoftIce, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 7.dp, vertical = 3.dp),
                                        ) {
                                            Text(tag, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = GhBody)
                                        }
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.parse("package:${app.packageName}")
                                        }
                                        context.startActivity(i)
                                    },
                                    border = BorderStroke(1.dp, GhNavy.copy(alpha = 0.35f)),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("App Info", fontSize = 11.sp, color = GhNavy, fontWeight = FontWeight.Bold)
                                }
                                if (app.riskLevel != "SAFE") {
                                    OutlinedButton(
                                        onClick = {
                                            val i = Intent(Intent.ACTION_DELETE).apply {
                                                data = Uri.parse("package:${app.packageName}")
                                            }
                                            context.startActivity(i)
                                        },
                                        border = BorderStroke(1.dp, GhRed.copy(alpha = 0.6f)),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = GhRed),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Text(" Uninstall", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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

@Composable
private fun ArmorStat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(10.dp), color = Color.White, border = BorderStroke(1.dp, GhBorder)) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = GhMuted)
            Text(value, fontSize = 19.sp, fontWeight = FontWeight.Black, color = color)
        }
    }
}
