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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.growhaz.verify.armor.AppArmorScanner
import com.growhaz.verify.armor.AppIconCache
import com.growhaz.verify.armor.AppRiskInfo
import com.growhaz.verify.armor.ArmorStore
import com.growhaz.verify.armor.ArmorVpnService
import com.growhaz.verify.armor.LinkGuardEngine
import com.growhaz.verify.armor.LinkScanResult
import com.growhaz.verify.armor.RemoteAccessAuditor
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ArmorScreen(
    sharedLinkInput: String? = null,
    onSharedLinkConsumed: () -> Unit = {},
    initialSubTab: Int = 0,
    subTabSignal: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        ArmorStore.init(context)
    }

    var subTab by remember {
        mutableIntStateOf(if (!sharedLinkInput.isNullOrBlank()) 1 else initialSubTab)
    }

    LaunchedEffect(subTabSignal) {
        if (subTabSignal > 0) {
            subTab = initialSubTab
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(subTab) {
        listState.scrollToItem(0)
    }

    var trafficFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Blocked, 2=Allowed
    var appFilter by remember { mutableIntStateOf(0) } // 0=All, 1=High, 2=Medium, 3=Trackers, 4=Safe
    var appSearch by remember { mutableStateOf("") }
    var linkUrl by remember { mutableStateOf("") }
    var linkBusy by remember { mutableStateOf(false) }
    var activeLinkResult by remember { mutableStateOf<LinkScanResult?>(null) }

    val vpnRunning by ArmorStore.vpnRunning.collectAsState()
    val blockTrackers by ArmorStore.blockTrackers.collectAsState()
    val protectEssential by ArmorStore.protectEssential.collectAsState()
    val blockedDomains by ArmorStore.blockedDomains.collectAsState()
    val allowedDomains by ArmorStore.allowedDomains.collectAsState()
    val trafficLogs by ArmorStore.trafficLogs.collectAsState()
    val totalQueries by ArmorStore.totalQueries.collectAsState()
    val blockedCount by ArmorStore.blockedCount.collectAsState()
    val appSummary by ArmorStore.appAudit.collectAsState()
    val linkHistory by ArmorStore.linkHistory.collectAsState()
    val remoteReport by ArmorStore.remoteReport.collectAsState()
    val remoteAlerts by ArmorStore.remoteAlerts.collectAsState()
    val blockRemoteRelays by ArmorStore.blockRemoteRelays.collectAsState()

    val displayedLinkResult = activeLinkResult ?: linkHistory.firstOrNull()

    LaunchedEffect(sharedLinkInput) {
        if (!sharedLinkInput.isNullOrBlank()) {
            subTab = 1
            val extracted = LinkGuardEngine.extractFirstUrl(sharedLinkInput)
            linkUrl = extracted
            onSharedLinkConsumed()
            linkBusy = true
            val res = LinkGuardEngine.analyzeLink(extracted)
            ArmorStore.recordLinkScan(res)
            activeLinkResult = res
            linkBusy = false
        }
    }

    var manualDomain by remember { mutableStateOf("") }
    var appBusy by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableIntStateOf(0) }
    var scanTotal by remember { mutableIntStateOf(0) }
    var remoteBusy by remember { mutableStateOf(false) }
    var selectedAppPkg by remember { mutableStateOf<String?>(null) }
    var pendingRefreshPkg by remember { mutableStateOf<String?>(null) }
    var refreshedBanner by remember { mutableStateOf<String?>(null) }

    val selectedApp = remember(selectedAppPkg, appSummary) {
        val pkg = selectedAppPkg ?: return@remember null
        appSummary?.apps?.firstOrNull { it.packageName == pkg }
    }

    // Auto-run remote trace once when user opens the Remote tab for the first time
    LaunchedEffect(subTab) {
        if (subTab == 3 && remoteReport == null && !remoteBusy) {
            remoteBusy = true
            val rep = RemoteAccessAuditor.runAudit(context)
            ArmorStore.saveRemoteReport(rep)
            remoteBusy = false
        }
    }

    val remoteSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        scope.launch {
            remoteBusy = true
            val rep = RemoteAccessAuditor.runAudit(context)
            ArmorStore.saveRemoteReport(rep)
            remoteBusy = false
        }
    }

    // Auto-recheck single app when returning from Android App Settings after toggling permissions OFF
    val appSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val pkg = pendingRefreshPkg
        pendingRefreshPkg = null
        if (!pkg.isNullOrBlank()) {
            scope.launch {
                val updated = AppArmorScanner.scanSingleApp(context, pkg)
                if (updated != null) {
                    ArmorStore.updateSingleApp(updated)
                    refreshedBanner = "Updated ${updated.appName}: ${updated.riskLevel} (score ${updated.riskScore})"
                }
            }
        }
    }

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
    val dateFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    val filteredLogs = remember(
        trafficLogs, trafficFilter, blockedDomains, allowedDomains, blockTrackers, protectEssential, blockRemoteRelays
    ) {
        trafficLogs.filter { ev ->
            val blockedNow = ArmorStore.isDomainCurrentlyBlocked(ev.domain)
            when (trafficFilter) {
                1 -> blockedNow
                2 -> !blockedNow
                else -> true
            }
        }.take(60)
    }

    val filteredAppRows = remember(appSummary, appFilter, appSearch) {
        val list = appSummary?.apps.orEmpty()
        val q = appSearch.trim().lowercase(Locale.ROOT)
        list.filter { app ->
            val matchesFilter = when (appFilter) {
                1 -> app.riskLevel == "HIGH"
                2 -> app.riskLevel == "MEDIUM"
                3 -> app.trackers.isNotEmpty()
                4 -> app.riskLevel == "SAFE"
                else -> true
            }
            val matchesQuery = q.isEmpty() ||
                app.appName.lowercase(Locale.ROOT).contains(q) ||
                app.packageName.lowercase(Locale.ROOT).contains(q)
            matchesFilter && matchesQuery
        }.chunked(3)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GhIceBg),
    ) {
        // Fixed compact header + 4-pill sub-nav so switching tabs is instantaneous
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Mobile Armor", fontSize = 20.sp, fontWeight = FontWeight.Black, color = GhNavy, modifier = Modifier.weight(1f))
                TinyPill(
                    if (vpnRunning) "GUARD ON" else "GUARD OFF",
                    if (vpnRunning) GhEmerald else GhMuted,
                    if (vpnRunning) GhEmeraldBg else Color.White,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    0 to ("Guard" to Icons.Outlined.Shield),
                    1 to ("Links" to Icons.Outlined.Link),
                    2 to ("Apps" to Icons.Outlined.Apps),
                    3 to ("Remote" to Icons.Outlined.PhonelinkLock),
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
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(40.dp),
                    ) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp))
                        Text(" $label", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        // Single virtualized LazyColumn for all 4 sub-tabs — zero lag even with 200+ apps
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // ─── SUB-TAB 0: DNS GUARD & OUTGOING DATA MONITOR ───
            if (subTab == 0) {
                item(key = "guard_card") {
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
                                        .size(46.dp)
                                        .background(if (vpnRunning) GhEmerald.copy(alpha = 0.2f) else GhSoftIce, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (vpnRunning) Icons.Outlined.GppGood else Icons.Outlined.Shield,
                                        contentDescription = null,
                                        tint = if (vpnRunning) GhEmerald else GhNavy,
                                        modifier = Modifier.size(26.dp),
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
                                        text = if (vpnRunning) "Monitoring outgoing domains & blocking threats" else "Tap below to monitor where your data goes",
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
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) {
                                Text(
                                    if (vpnRunning) "Stop Mobile Armor" else "Activate Mobile Armor",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                )
                            }
                        }
                    }
                }

                item(key = "guard_rules") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, GhBorder),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Protect OTP, Messages & Google Verification", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                                    Text("Bypasses SMS/RCS, WhatsApp, Play Services & Google auth so OTPs never get delayed.", fontSize = 11.sp, color = GhMuted)
                                }
                                Switch(
                                    checked = protectEssential,
                                    onCheckedChange = { enabled ->
                                        ArmorStore.setProtectEssential(enabled)
                                        if (vpnRunning) {
                                            val reloadIntent = Intent(context, ArmorVpnService::class.java).setAction(ArmorVpnService.ACTION_RELOAD)
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                context.startForegroundService(reloadIntent)
                                            } else {
                                                context.startService(reloadIntent)
                                            }
                                        }
                                    },
                                    colors = SwitchDefaults.colors(checkedTrackColor = GhEmerald),
                                )
                            }

                            HorizontalDivider(color = GhBorder)

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Block Ad & Telemetry Trackers", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                                    Text("Stops known tracking SDKs. You can allow any domain below.", fontSize = 11.sp, color = GhMuted)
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
                                            ArmorStore.blockDomain(manualDomain)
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

                            if (blockedDomains.isNotEmpty() || allowedDomains.isNotEmpty()) {
                                HorizontalDivider(color = GhBorder)
                                Text(
                                    "Active Custom Rules (${blockedDomains.size} blocked · ${allowedDomains.size} allowed)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GhNavy,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    blockedDomains.sorted().forEach { dom ->
                                        RuleChip(domain = dom, isAllowed = false) { ArmorStore.removeRule(dom) }
                                    }
                                    allowedDomains.sorted().forEach { dom ->
                                        RuleChip(domain = dom, isAllowed = true) { ArmorStore.removeRule(dom) }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "traffic_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(0 to "All", 1 to "Blocked", 2 to "Allowed").forEach { (idx, label) ->
                                val active = trafficFilter == idx
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (active) GhNavy else Color.White,
                                    border = BorderStroke(1.dp, if (active) GhNavy else GhBorder),
                                    modifier = Modifier.clickable { trafficFilter = idx },
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (active) Color.White else GhNavy,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredLogs.isEmpty()) {
                    item(key = "traffic_empty") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, GhBorder),
                        ) {
                            Text(
                                if (vpnRunning) "No matching outgoing DNS requests yet." else "Activate Mobile Armor above to see what servers your apps contact and what data is sent.",
                                fontSize = 12.sp,
                                color = GhMuted,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                } else {
                    items(filteredLogs, key = { "dns_${it.id}" }) { ev ->
                        val liveDecision = ArmorStore.evaluateDomain(ev.domain)
                        val isBlockedNow = liveDecision.blocked
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isBlockedNow) GhRedBg else Color.White,
                            border = BorderStroke(1.dp, if (isBlockedNow) GhRed.copy(alpha = 0.45f) else GhBorder),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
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
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(timeFmt.format(Date(ev.timestampMs)), fontSize = 10.sp, color = GhMuted)
                                            TinyPill(ev.queryType, GhNavy, GhSoftIce)
                                            TinyPill(
                                                liveDecision.category,
                                                if (isBlockedNow) GhRed else GhEmerald,
                                                if (isBlockedNow) GhRed.copy(alpha = 0.12f) else GhEmeraldBg,
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (isBlockedNow) ArmorStore.allowDomain(ev.domain) else ArmorStore.blockDomain(ev.domain)
                                        },
                                        border = BorderStroke(1.dp, if (isBlockedNow) GhEmerald else GhRed),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = Color.White,
                                            contentColor = if (isBlockedNow) GhEmerald else GhRed,
                                        ),
                                    ) {
                                        Text(if (isBlockedNow) "Allow" else "Block", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text("Data sent: ${ev.dataTransferred.ifBlank { liveDecision.dataTransferred }}", fontSize = 11.sp, color = GhBody)
                                Text(
                                    (if (isBlockedNow) "Why blocked: " else "Status: ") + liveDecision.reason,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isBlockedNow) GhRed else GhEmerald,
                                )
                            }
                        }
                    }
                }
            }

            // ─── SUB-TAB 1: LINK & PHISHING / APK CHECKER ───
            if (subTab == 1) {
                item(key = "link_input") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, GhBorder),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Inspect Any Link Before Opening", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                            Text(
                                "Checks for phishing domains, brand impersonation, hidden redirects, raw IP hosts, and suspicious direct APK downloads.",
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
                                    activeLinkResult = null
                                    scope.launch {
                                        val res = LinkGuardEngine.analyzeLink(linkUrl)
                                        ArmorStore.recordLinkScan(res)
                                        activeLinkResult = res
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
                }

                displayedLinkResult?.let { res ->
                    item(key = "link_result_${res.scannedAtMs}") {
                        val isBlockedNow = ArmorStore.isDomainCurrentlyBlocked(res.finalUrl)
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
                                res.findings.forEach { f -> Text("• $f", fontSize = 12.sp, color = GhBody) }
                                if (res.verdict != "SAFE" || isBlockedNow) {
                                    OutlinedButton(
                                        onClick = {
                                            if (isBlockedNow) ArmorStore.allowDomain(res.finalUrl) else ArmorStore.blockDomain(res.finalUrl)
                                        },
                                        border = BorderStroke(1.5.dp, if (isBlockedNow) GhEmerald else GhRed),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = Color.White,
                                            contentColor = if (isBlockedNow) GhEmerald else GhRed,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(
                                            imageVector = if (isBlockedNow) Icons.Outlined.CheckCircle else Icons.Outlined.Block,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            if (isBlockedNow) "  Allow This Domain in Mobile Armor" else "  Block This Domain in Mobile Armor",
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (linkHistory.size > 1) {
                    item(key = "link_hist_title") {
                        Text("Recent Link Scans (${linkHistory.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                    }
                    items(linkHistory.drop(1).take(10), key = { "${it.inputUrl}_${it.scannedAtMs}" }) { item ->
                        val badgeColor = when (item.verdict) {
                            "SAFE" -> GhEmerald
                            "SUSPICIOUS" -> GhAmber
                            else -> GhRed
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { activeLinkResult = item },
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, GhBorder),
                        ) {
                            Row(
                                Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.finalUrl, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(dateFmt.format(Date(item.scannedAtMs)), fontSize = 10.sp, color = GhMuted)
                                }
                                TinyPill("${item.verdict} · ${item.riskScore}", badgeColor, badgeColor.copy(alpha = 0.14f))
                            }
                        }
                    }
                }
            }

            // ─── SUB-TAB 2: FAST 3-COLUMN ICON GRID APP AUDITOR ───
            if (subTab == 2) {
                item(key = "apps_scan_btn") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                appBusy = true
                                scanProgress = 0
                                scanTotal = 0
                                refreshedBanner = null
                                scope.launch {
                                    val summary = AppArmorScanner.scanInstalledApps(context) { done, total ->
                                        scanProgress = done
                                        scanTotal = total
                                    }
                                    ArmorStore.saveAppAudit(summary)
                                    appBusy = false
                                }
                            },
                            enabled = !appBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            if (appBusy) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (scanTotal > 0) "Scanning $scanProgress / $scanTotal apps..." else "Scanning installed apps...",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                )
                            } else {
                                Icon(Icons.Outlined.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    if (appSummary == null) "  Scan Installed Apps" else "  Rescan Installed Apps",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                )
                            }
                        }

                        if (appBusy && scanTotal > 0) {
                            LinearProgressIndicator(
                                progress = { scanProgress.toFloat() / scanTotal.toFloat() },
                                color = GhPink,
                                trackColor = Color.White,
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
                            )
                        }

                        refreshedBanner?.let { msg ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = GhEmeraldBg,
                                border = BorderStroke(1.dp, GhEmerald),
                            ) {
                                Text(msg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF065F46), modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                }

                appSummary?.let { summary ->
                    item(key = "apps_overview") {
                        val smsCount = remember(summary) {
                            summary.apps.count { a -> a.permissions.any { it.granted && it.permission.contains("SMS") } }
                        }
                        val gpsCount = remember(summary) {
                            summary.apps.count { a -> a.permissions.any { it.granted && it.permission.contains("LOCATION") } }
                        }
                        val mediaCount = remember(summary) {
                            summary.apps.count { a -> a.permissions.any { it.granted && (it.permission.contains("CAMERA") || it.permission.contains("RECORD_AUDIO")) } }
                        }
                        val trackerAppCount = remember(summary) {
                            summary.apps.count { it.trackers.isNotEmpty() }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Saved scan · ${dateFmt.format(Date(summary.scannedAtMs))} · Tap any app icon for full details",
                                fontSize = 11.sp,
                                color = GhMuted,
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, GhBorder),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Data Going Out Overview", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                        MiniExposureStat("SMS/OTP", "$smsCount", if (smsCount > 0) GhRed else GhEmerald, Modifier.weight(1f))
                                        MiniExposureStat("GPS", "$gpsCount", if (gpsCount > 0) GhAmber else GhEmerald, Modifier.weight(1f))
                                        MiniExposureStat("Cam/Mic", "$mediaCount", if (mediaCount > 0) GhNavy else GhEmerald, Modifier.weight(1f))
                                        MiniExposureStat("Trackers", "$trackerAppCount", if (trackerAppCount > 0) GhPink else GhEmerald, Modifier.weight(1f))
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = appSearch,
                                onValueChange = { appSearch = it },
                                placeholder = { Text("Search ${summary.totalScanned} apps...", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = GhMuted, modifier = Modifier.size(18.dp)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    0 to "All (${summary.totalScanned})",
                                    1 to "High (${summary.highRiskCount})",
                                    2 to "Med (${summary.mediumRiskCount})",
                                    3 to "Trackers ($trackerAppCount)",
                                    4 to "Safe",
                                ).forEach { (idx, label) ->
                                    val active = appFilter == idx
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (active) GhNavy else Color.White,
                                        border = BorderStroke(1.dp, if (active) GhNavy else GhBorder),
                                        modifier = Modifier.clickable { appFilter = idx },
                                    ) {
                                        Text(
                                            label,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (active) Color.White else GhNavy,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filteredAppRows.isEmpty()) {
                        item(key = "apps_empty_filter") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, GhBorder),
                            ) {
                                Text("No apps match this filter.", fontSize = 12.sp, color = GhMuted, modifier = Modifier.padding(14.dp))
                            }
                        }
                    } else {
                        items(filteredAppRows, key = { row -> row.first().packageName }) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                row.forEach { app ->
                                    AppIconTile(
                                        app = app,
                                        modifier = Modifier.weight(1f),
                                        onClick = { selectedAppPkg = app.packageName },
                                    )
                                }
                                repeat(3 - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // ─── SUB-TAB 3: REMOTE ACCESS & MESSAGE-SPY TRACE ───
            if (subTab == 3) {
                item(key = "remote_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                remoteBusy = true
                                scope.launch {
                                    val rep = RemoteAccessAuditor.runAudit(context)
                                    ArmorStore.saveRemoteReport(rep)
                                    remoteBusy = false
                                }
                            },
                            enabled = !remoteBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            if (remoteBusy) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.PhonelinkLock, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                if (remoteReport == null) "  Run Remote Access & Spy Trace" else "  Re-run Remote Trace",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, GhBorder),
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Auto-Block Remote Control Relays", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                                    Text("Blocks AnyDesk, TeamViewer, RustDesk, Ngrok & reverse-tunnel relay servers when Guard is ON.", fontSize = 11.sp, color = GhMuted)
                                }
                                Switch(
                                    checked = blockRemoteRelays,
                                    onCheckedChange = { ArmorStore.setBlockRemoteRelays(it) },
                                    colors = SwitchDefaults.colors(checkedTrackColor = GhPink),
                                )
                            }
                        }
                    }
                }

                remoteReport?.let { rep ->
                    item(key = "remote_status") {
                        val statusColor = when (rep.overallStatus) {
                            "CRITICAL" -> GhRed
                            "WARNING" -> GhAmber
                            else -> GhEmerald
                        }
                        val statusBg = when (rep.overallStatus) {
                            "CRITICAL" -> GhRedBg
                            "WARNING" -> GhAmberBg
                            else -> GhEmeraldBg
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = statusBg,
                                border = BorderStroke(1.5.dp, statusColor),
                            ) {
                                Row(
                                    Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = if (rep.overallStatus == "CLEAR") Icons.Outlined.GppGood else Icons.Outlined.WarningAmber,
                                        contentDescription = null,
                                        tint = statusColor,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            when (rep.overallStatus) {
                                                "CRITICAL" -> "REMOTE ACCESS OR SPY RISK FOUND"
                                                "WARNING" -> "REVIEW RECOMMENDED"
                                                else -> "NO REMOTE CONTROL DETECTED"
                                            },
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black,
                                            color = statusColor,
                                        )
                                        Text("Saved trace · ${dateFmt.format(Date(rep.scannedAtMs))}", fontSize = 11.sp, color = GhBody)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                ArmorStat("Critical", "${rep.criticalCount}", GhRed, Modifier.weight(1f))
                                ArmorStat("High", "${rep.highCount}", GhAmber, Modifier.weight(1f))
                                ArmorStat("Relay Hits", "${remoteAlerts.size}", GhNavy, Modifier.weight(1f))
                            }
                        }
                    }
                }

                item(key = "remote_relays_title") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Traced Remote-Control Servers (${remoteAlerts.size})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = GhNavy,
                            modifier = Modifier.weight(1f),
                        )
                        if (remoteAlerts.isNotEmpty()) {
                            IconButton(onClick = { ArmorStore.clearRemoteAlerts() }) {
                                Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear remote alerts", tint = GhMuted)
                            }
                        }
                    }
                }

                if (remoteAlerts.isEmpty()) {
                    item(key = "remote_relays_empty") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = GhEmeraldBg,
                            border = BorderStroke(1.dp, GhEmerald.copy(alpha = 0.4f)),
                        ) {
                            Text(
                                "No remote-control relay servers (AnyDesk, TeamViewer, RustDesk, Ngrok, Reverse Tunnels) detected in DNS Guard logs.",
                                fontSize = 11.sp,
                                color = Color(0xFF065F46),
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                } else {
                    items(remoteAlerts.take(25), key = { "rel_${it.id}" }) { ev ->
                        val isBlockedNow = remember(ev.domain, blockedDomains, allowedDomains, blockRemoteRelays) {
                            ArmorStore.isDomainCurrentlyBlocked(ev.domain)
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = GhRedBg,
                            border = BorderStroke(1.dp, GhRed.copy(alpha = 0.5f)),
                        ) {
                            Row(
                                Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(ev.domain, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = GhNavy)
                                    Text("${timeFmt.format(Date(ev.timestampMs))} · ${ev.reason}", fontSize = 10.sp, color = GhRed)
                                }
                                OutlinedButton(
                                    onClick = { if (isBlockedNow) ArmorStore.allowDomain(ev.domain) else ArmorStore.blockDomain(ev.domain) },
                                    border = BorderStroke(1.dp, if (isBlockedNow) GhEmerald else GhRed),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = if (isBlockedNow) GhEmerald else GhRed),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(if (isBlockedNow) "Allow" else "Cut / Block", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                remoteReport?.let { rep ->
                    if (rep.findings.isNotEmpty()) {
                        item(key = "remote_findings_title") {
                            Text("Detected Remote Access & Message Risks (${rep.findings.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                        }
                        items(rep.findings, key = { it.id }) { f ->
                            val fColor = when (f.severity) {
                                "CRITICAL" -> GhRed
                                "HIGH" -> GhAmber
                                else -> GhNavy
                            }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(13.dp),
                                color = Color.White,
                                border = BorderStroke(1.5.dp, fColor.copy(alpha = 0.55f)),
                            ) {
                                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TinyPill(f.severity, fColor, fColor.copy(alpha = 0.14f))
                                        Text(f.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy, modifier = Modifier.weight(1f))
                                    }
                                    Text(f.detail, fontSize = 12.sp, color = GhBody)
                                    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = GhSoftIce) {
                                        Text("Trace: ${f.traceTarget}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = GhNavy, modifier = Modifier.padding(8.dp))
                                    }
                                    val btnLabel = when (f.actionType) {
                                        "ACCESSIBILITY" -> "Open Accessibility"
                                        "NOTIFICATIONS" -> "Revoke Access"
                                        "ADMIN" -> "Security / Admins"
                                        "DEV_OPTIONS" -> "Developer Options"
                                        "CAST" -> "Cast / Displays"
                                        "UNINSTALL" -> "Uninstall"
                                        else -> "Fix Permissions"
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val intent = when (f.actionType) {
                                                "ACCESSIBILITY" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                                "NOTIFICATIONS" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                                "ADMIN" -> Intent(Settings.ACTION_SECURITY_SETTINGS)
                                                "DEV_OPTIONS" -> Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                                "CAST" -> Intent(Settings.ACTION_CAST_SETTINGS)
                                                "UNINSTALL" -> if (!f.packageName.isNullOrBlank()) Intent(Intent.ACTION_DELETE).setData(Uri.parse("package:${f.packageName}")) else Intent(Settings.ACTION_SETTINGS)
                                                else -> if (!f.packageName.isNullOrBlank()) Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:${f.packageName}")) else Intent(Settings.ACTION_SETTINGS)
                                            }
                                            runCatching { remoteSettingsLauncher.launch(intent) }
                                                .onFailure { runCatching { remoteSettingsLauncher.launch(Intent(Settings.ACTION_SETTINGS)) } }
                                        },
                                        border = BorderStroke(1.dp, fColor.copy(alpha = 0.65f)),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = fColor),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(btnLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (rep.passedChecks.isNotEmpty()) {
                        item(key = "remote_passed") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, GhBorder),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Passed Security Checks (${rep.passedChecks.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                                    rep.passedChecks.forEach { chk ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = GhEmerald, modifier = Modifier.size(16.dp))
                                            Text(chk, fontSize = 12.sp, color = GhBody)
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

    // ─── DETAIL BOTTOM SHEET WHEN TAPPING ANY APP ICON ───
    selectedApp?.let { app ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedAppPkg = null },
            sheetState = sheetState,
            containerColor = Color.White,
        ) {
            AppDetailSheetContent(
                app = app,
                blockedDomains = blockedDomains,
                allowedDomains = allowedDomains,
                blockTrackers = blockTrackers,
                onFixPermissions = {
                    pendingRefreshPkg = app.packageName
                    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${app.packageName}")
                    }
                    appSettingsLauncher.launch(i)
                },
                onUninstall = {
                    val i = Intent(Intent.ACTION_DELETE).apply {
                        data = Uri.parse("package:${app.packageName}")
                    }
                    context.startActivity(i)
                },
            )
        }
    }
}

@Composable
private fun AppIconTile(
    app: AppRiskInfo,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState(
        initialValue = AppIconCache.getCached(app.packageName),
        key1 = app.packageName,
    ) {
        if (value == null) {
            value = AppIconCache.loadIcon(context, app.packageName)
        }
    }

    val badgeColor = when (app.riskLevel) {
        "HIGH" -> GhRed
        "MEDIUM" -> GhAmber
        else -> GhEmerald
    }
    val dataMicro = remember(app) { buildDataOutMicroSummary(app) }

    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(
            width = if (app.riskLevel == "HIGH") 1.5.dp else 1.dp,
            color = if (app.riskLevel == "HIGH") GhRed.copy(alpha = 0.55f) else GhBorder,
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GhSoftIce),
                    contentAlignment = Alignment.Center,
                ) {
                    val img = icon
                    if (img != null) {
                        Image(bitmap = img, contentDescription = app.appName, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                    } else {
                        Icon(Icons.Outlined.Apps, contentDescription = null, tint = GhMuted, modifier = Modifier.size(26.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(badgeColor.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        "${app.riskScore}",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = badgeColor,
                    )
                }
            }
            Text(
                text = app.appName,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = GhNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                text = dataMicro,
                fontSize = 9.sp,
                color = if (app.riskLevel == "HIGH") GhRed else GhMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun buildDataOutMicroSummary(app: AppRiskInfo): String {
    val parts = mutableListOf<String>()
    val activePerms = app.permissions.filter { it.granted }
    if (activePerms.any { it.permission.contains("SMS") }) parts.add("SMS")
    if (activePerms.any { it.permission.contains("LOCATION") }) parts.add("GPS")
    if (activePerms.any { it.permission.contains("CONTACTS") }) parts.add("Contacts")
    if (activePerms.any { it.permission.contains("CAMERA") || it.permission.contains("RECORD_AUDIO") }) parts.add("Cam/Mic")
    if (activePerms.any { it.permission.contains("SYSTEM_ALERT") }) parts.add("Overlay")
    if (app.trackers.isNotEmpty()) parts.add("${app.trackers.size} SDK")
    return if (parts.isEmpty()) {
        if (app.isSideloaded) "Sideloaded" else "Clean"
    } else {
        parts.take(2).joinToString(" · ")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppDetailSheetContent(
    app: AppRiskInfo,
    blockedDomains: Set<String>,
    allowedDomains: Set<String>,
    blockTrackers: Boolean,
    onFixPermissions: () -> Unit,
    onUninstall: () -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState(
        initialValue = AppIconCache.getCached(app.packageName),
        key1 = app.packageName,
    ) {
        if (value == null) value = AppIconCache.loadIcon(context, app.packageName)
    }

    val badgeColor = when (app.riskLevel) {
        "HIGH" -> GhRed
        "MEDIUM" -> GhAmber
        else -> GhEmerald
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(GhSoftIce),
                contentAlignment = Alignment.Center,
            ) {
                val img = icon
                if (img != null) {
                    Image(bitmap = img, contentDescription = app.appName, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)))
                } else {
                    Icon(Icons.Outlined.Apps, contentDescription = null, tint = GhMuted, modifier = Modifier.size(28.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(app.appName, fontSize = 17.sp, fontWeight = FontWeight.Black, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${app.packageName} · v${app.versionName}", fontSize = 10.sp, color = GhMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Source: ${app.installSource}", fontSize = 10.sp, color = if (app.isSideloaded) GhRed else GhMuted)
            }
            TinyPill("${app.riskLevel} · ${app.riskScore}", badgeColor, badgeColor.copy(alpha = 0.14f))
        }

        if (app.whyHarmfulSummary.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = when (app.riskLevel) {
                    "HIGH" -> GhRedBg
                    "MEDIUM" -> GhAmberBg
                    else -> GhEmeraldBg
                },
            ) {
                Text("Why flagged: ${app.whyHarmfulSummary}", fontSize = 12.sp, color = GhBody, modifier = Modifier.padding(12.dp))
            }
        }

        if (app.permissions.isNotEmpty()) {
            Text("What Data Can Be Sent to Servers", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
            app.permissions.forEach { perm ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = if (perm.granted) GhRedBg.copy(alpha = 0.75f) else GhEmeraldBg.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, if (perm.granted) GhRed.copy(alpha = 0.35f) else GhEmerald.copy(alpha = 0.35f)),
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(perm.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy, modifier = Modifier.weight(1f))
                            TinyPill(if (perm.granted) "ACTIVE — CAN SEND" else "TURNED OFF — SAFE", if (perm.granted) GhRed else GhEmerald, Color.White)
                        }
                        Text("Data sent: ${perm.dataSentToServers}", fontSize = 11.sp, color = GhBody)
                        Text(perm.whyRisky, fontSize = 10.sp, color = GhMuted)
                    }
                }
            }
        }

        if (app.trackers.isNotEmpty()) {
            Text("Embedded Tracker SDKs (${app.trackers.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
            app.trackers.forEach { tracker ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = GhSoftIce,
                    border = BorderStroke(1.dp, GhBorder),
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Security, contentDescription = null, tint = GhNavy, modifier = Modifier.size(14.dp))
                            Text(tracker.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                        }
                        Text("Collects: ${tracker.dataCollected}", fontSize = 10.sp, color = GhBody)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            tracker.serverDomains.forEach { dom ->
                                val isBlockedDom = remember(dom, blockedDomains, allowedDomains, blockTrackers) {
                                    ArmorStore.isDomainCurrentlyBlocked(dom)
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isBlockedDom) GhRedBg else Color.White,
                                    border = BorderStroke(1.dp, if (isBlockedDom) GhRed else GhEmerald),
                                    modifier = Modifier.clickable {
                                        if (isBlockedDom) ArmorStore.allowDomain(dom) else ArmorStore.blockDomain(dom)
                                    },
                                ) {
                                    Text(
                                        "$dom · ${if (isBlockedDom) "Blocked" else "Tap to Block"}",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isBlockedDom) GhRed else GhEmerald,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (app.fixSteps.isNotEmpty()) {
            Text("How to Fix Without Uninstalling", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
            app.fixSteps.forEach { step -> Text("• $step", fontSize = 11.sp, color = GhBody) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onFixPermissions,
                colors = ButtonDefaults.buttonColors(containerColor = GhNavy),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(46.dp),
            ) {
                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("  Fix Permissions", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (app.riskLevel != "SAFE") {
                OutlinedButton(
                    onClick = onUninstall,
                    border = BorderStroke(1.5.dp, GhRed.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GhRed),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  Uninstall", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun MiniExposureStat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp), color = GhSoftIce) {
        Column(Modifier.padding(vertical = 7.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.Black, color = color)
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = GhMuted, maxLines = 1)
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

@Composable
private fun TinyPill(text: String, fg: Color, bg: Color) {
    Box(
        modifier = Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

@Composable
private fun RuleChip(domain: String, isAllowed: Boolean, onRemove: () -> Unit) {
    val fg = if (isAllowed) GhEmerald else GhRed
    val bg = if (isAllowed) GhEmeraldBg else GhRedBg
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.45f)),
        modifier = Modifier.clickable { onRemove() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("${if (isAllowed) "ALLOW" else "BLOCK"} · $domain", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = fg)
            Icon(Icons.Outlined.Close, contentDescription = "Remove rule", tint = fg, modifier = Modifier.size(12.dp))
        }
    }
}
