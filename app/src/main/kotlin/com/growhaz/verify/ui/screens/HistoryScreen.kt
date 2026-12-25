package com.growhaz.verify.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.growhaz.verify.data.HistoryDoc
import com.growhaz.verify.data.HistoryLog
import com.growhaz.verify.data.SupabaseService
import com.growhaz.verify.ui.theme.GhBorder
import com.growhaz.verify.ui.theme.GhIceBg
import com.growhaz.verify.ui.theme.GhMuted
import com.growhaz.verify.ui.theme.GhNavy
import com.growhaz.verify.ui.theme.GhPink
import com.growhaz.verify.ui.theme.GhSoftIce
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(supabase: SupabaseService) {
    val scope = rememberCoroutineScope()
    var docs by remember { mutableStateOf<List<HistoryDoc>>(emptyList()) }
    var logs by remember { mutableStateOf<List<HistoryLog>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun refresh() {
        loading = true
        scope.launch {
            val (d, l) = supabase.fetchHistory()
            docs = d
            logs = l
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GhIceBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Verification History", fontSize = 22.sp, fontWeight = FontWeight.Black, color = GhNavy)
                Text("Database Ledger documents & word-hash checks.", fontSize = 13.sp, color = GhMuted)
            }
            IconButton(
                onClick = { refresh() },
                modifier = Modifier.background(Color.White, RoundedCornerShape(10.dp)),
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = GhNavy)
            }
        }

        if (loading) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GhNavy)
            }
        }

        Text("Issued Documents (${docs.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy)
        if (!loading && docs.isEmpty()) {
            Text("No issued documents yet.", fontSize = 12.sp, color = GhMuted)
        } else {
            docs.forEach { d ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, GhBorder),
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, tint = GhNavy, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.documentName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${d.trackingId} | ${d.wordCount} words", fontSize = 11.sp, color = GhMuted)
                        }
                        Box(
                            modifier = Modifier
                                .background(if (d.anchorOnBlockchain) Color(0xFFFDF2F8) else GhSoftIce, RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                if (d.anchorOnBlockchain) "On-Chain" else "DB",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (d.anchorOnBlockchain) GhPink else GhNavy,
                            )
                        }
                    }
                }
            }
        }

        Text("Recent Checks (${logs.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy, modifier = Modifier.padding(top = 8.dp))
        if (!loading && logs.isEmpty()) {
            Text("No verification checks yet.", fontSize = 12.sp, color = GhMuted)
        } else {
            logs.forEach { l ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, GhBorder),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.documentName, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GhNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Status: ${l.status.uppercase()}", fontSize = 11.sp, color = GhMuted)
                        }
                        Box(
                            modifier = Modifier
                                .background(GhNavy, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("${l.verificationScore.toInt()}%", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
