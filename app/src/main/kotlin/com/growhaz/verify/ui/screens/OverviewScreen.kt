package com.growhaz.verify.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.growhaz.verify.armor.ArmorStore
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

@Composable
fun OverviewScreen(
    onOpenArmorSubTab: (Int) -> Unit,
    onOpenVerify: () -> Unit,
    onOpenIssue: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        ArmorStore.init(context)
    }

    val vpnRunning by ArmorStore.vpnRunning.collectAsState()
    val totalQueries by ArmorStore.totalQueries.collectAsState()
    val blockedCount by ArmorStore.blockedCount.collectAsState()
    val trafficLogs by ArmorStore.trafficLogs.collectAsState()
    val appAudit by ArmorStore.appAudit.collectAsState()
    val remoteReport by ArmorStore.remoteReport.collectAsState()
    val remoteAlerts by ArmorStore.remoteAlerts.collectAsState()

    val dnsBreakdown = remember(trafficLogs) {
        val trackers = trafficLogs.count { it.category.contains("Tracker", ignoreCase = true) }
        val api = trafficLogs.count { it.category.contains("System", ignoreCase = true) || it.category.contains("API", ignoreCase = true) }
        val msg = trafficLogs.count { it.category.contains("Messaging", ignoreCase = true) }
        Triple(trackers, api, msg)
    }

    val appExposure = remember(appAudit) {
        val apps = appAudit?.apps.orEmpty()
        val sms = apps.count { a -> a.permissions.any { it.granted && it.permission.contains("SMS") } }
        val gps = apps.count { a -> a.permissions.any { it.granted && it.permission.contains("LOCATION") } }
        val camMic = apps.count { a -> a.permissions.any { it.granted && (it.permission.contains("CAMERA") || it.permission.contains("RECORD_AUDIO")) } }
        val trackers = apps.count { it.trackers.isNotEmpty() }
        listOf(
            Triple("SMS/OTP", sms, if (sms > 0) GhRed else GhEmerald),
            Triple("GPS", gps, if (gps > 0) GhAmber else GhEmerald),
            Triple("Cam/Mic", camMic, if (camMic > 0) GhNavy else GhEmerald),
            Triple("Trackers", trackers, if (trackers > 0) GhPink else GhEmerald),
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(GhIceBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Live Protection Banner
        item(key = "hero") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = GhNavy,
                border = BorderStroke(1.5.dp, if (vpnRunning) GhEmerald else GhPink),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(if (vpnRunning) GhEmerald.copy(alpha = 0.22f) else GhPink.copy(alpha = 0.22f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (vpnRunning) Icons.Outlined.GppGood else Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (vpnRunning) GhEmerald else GhPink,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (vpnRunning) "DEVICE PROTECTED" else "ARMOR PAUSED",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                            )
                            Text(
                                text = if (vpnRunning) "Live DNS shield active · OTP & Google safe" else "Turn on Guard to monitor outgoing data live",
                                fontSize = 12.sp,
                                color = Color(0xFFD8E2EB),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        HeroStat("Domains", "$totalQueries", Color.White, Modifier.weight(1f))
                        HeroStat("Blocked", "$blockedCount", GhPink, Modifier.weight(1f))
                        HeroStat("Relays", "${remoteAlerts.size}", if (remoteAlerts.isNotEmpty()) GhRed else GhEmerald, Modifier.weight(1f))
                    }

                    Button(
                        onClick = { onOpenArmorSubTab(0) },
                        colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                    ) {
                        Text(if (vpnRunning) "View Live Outgoing Traffic" else "Activate Mobile Armor", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }

        // 2. What Data Is Going Out Summary
        item(key = "data_out") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(1.dp, GhBorder),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("What Data Is Going Out", fontSize = 14.sp, fontWeight = FontWeight.Black, color = GhNavy, modifier = Modifier.weight(1f))
                        val remStatus = remoteReport?.overallStatus ?: "NOT SCANNED"
                        val remColor = when (remStatus) {
                            "CRITICAL" -> GhRed
                            "WARNING" -> GhAmber
                            "CLEAR" -> GhEmerald
                            else -> GhMuted
                        }
                        val remBg = when (remStatus) {
                            "CRITICAL" -> GhRedBg
                            "WARNING" -> GhAmberBg
                            "CLEAR" -> GhEmeraldBg
                            else -> GhSoftIce
                        }
                        Box(
                            modifier = Modifier.background(remBg, RoundedCornerShape(999.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text("Remote: $remStatus", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = remColor)
                        }
                    }

                    Text("Outgoing DNS Traffic Breakdown", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = GhMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        DataChip("Trackers", "${dnsBreakdown.first}", GhPink, Modifier.weight(1f))
                        DataChip("Cloud/API", "${dnsBreakdown.second}", GhNavy, Modifier.weight(1f))
                        DataChip("Messaging", "${dnsBreakdown.third}", GhEmerald, Modifier.weight(1f))
                        DataChip("Relays", "${remoteAlerts.size}", if (remoteAlerts.isNotEmpty()) GhRed else GhMuted, Modifier.weight(1f))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            if (appAudit != null) "Installed App Exposure (${appAudit?.totalScanned} apps)" else "Installed App Exposure (not scanned yet)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = GhMuted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Open Apps",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = GhPink,
                            modifier = Modifier.clickable { onOpenArmorSubTab(2) },
                        )
                    }

                    if (appAudit != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            appExposure.forEach { (label, count, color) ->
                                DataChip(label, "$count", color, Modifier.weight(1f))
                            }
                        }
                    } else {
                        Text(
                            "Tap App Data Audit below to scan installed apps as a fast icon grid and see which apps access SMS, GPS, Camera, Mic, or tracker SDKs.",
                            fontSize = 11.sp,
                            color = GhBody,
                        )
                    }
                }
            }
        }

        // 3. Quick Security Actions (2x2)
        item(key = "quick_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mobile Armor Modules", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    ActionTile(
                        title = "Guard & Traffic",
                        subtitle = "Live DNS & block rules",
                        icon = Icons.Outlined.Shield,
                        accent = GhPink,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenArmorSubTab(0) },
                    )
                    ActionTile(
                        title = "App Data Audit",
                        subtitle = "Icon grid & SDK scan",
                        icon = Icons.Outlined.Apps,
                        accent = GhNavy,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenArmorSubTab(2) },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    ActionTile(
                        title = "Remote Trace",
                        subtitle = "Detect spy & mirrors",
                        icon = Icons.Outlined.PhonelinkLock,
                        accent = GhRed,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenArmorSubTab(3) },
                    )
                    ActionTile(
                        title = "Check Link",
                        subtitle = "Phishing & APK guard",
                        icon = Icons.Outlined.Link,
                        accent = GhAmber,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpenArmorSubTab(1) },
                    )
                }
            }
        }

        // 4. Trust & Reports Shortcuts
        item(key = "trust_shortcuts") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Documents & Reports", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, GhBorder),
                ) {
                    Column {
                        ShortcutRow("Verify Document", "Offline OCR & word-hash tamper check", Icons.Outlined.DocumentScanner, onOpenVerify)
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(GhBorder))
                        ShortcutRow("Issue Document", "Save fingerprint to GrowHaz DB", Icons.AutoMirrored.Outlined.NoteAdd, onOpenIssue)
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(GhBorder))
                        ShortcutRow("My Profile & Reports", "Security scans, docs & services", Icons.Outlined.Person, onOpenProfile)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(10.dp), color = Color(0xFF0D2F52)) {
        Column(Modifier.padding(vertical = 9.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 19.sp, fontWeight = FontWeight.Black, color = color)
            Text(label.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB8C9D9))
        }
    }
}

@Composable
private fun DataChip(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(9.dp), color = GhSoftIce) {
        Column(Modifier.padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.Black, color = color)
            Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = GhMuted, maxLines = 1)
        }
    }
}

@Composable
private fun ActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, GhBorder),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier.size(38.dp).background(accent.copy(alpha = 0.12f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy, maxLines = 1)
                Text(subtitle, fontSize = 10.sp, color = GhMuted, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ShortcutRow(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(36.dp).background(GhSoftIce, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = GhNavy, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
            Text(subtitle, fontSize = 11.sp, color = GhMuted)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = GhMuted)
    }
}
