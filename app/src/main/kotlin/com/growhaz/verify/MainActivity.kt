package com.growhaz.verify

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.growhaz.verify.armor.ArmorStore
import com.growhaz.verify.data.SettingsStore
import com.growhaz.verify.data.SupabaseService
import com.growhaz.verify.ui.screens.ArmorScreen
import com.growhaz.verify.ui.screens.AuthScreen
import com.growhaz.verify.ui.screens.HistoryScreen
import com.growhaz.verify.ui.screens.IssueScreen
import com.growhaz.verify.ui.screens.SettingsScreen
import com.growhaz.verify.ui.screens.VerifyScreen
import com.growhaz.verify.ui.theme.GhMuted
import com.growhaz.verify.ui.theme.GhNavy
import com.growhaz.verify.ui.theme.GhPink
import com.growhaz.verify.ui.theme.GrowHazTheme

private enum class AppTab(val label: String, val icon: ImageVector) {
    VERIFY("Verify", Icons.Outlined.DocumentScanner),
    ARMOR("Armor", Icons.Outlined.Shield),
    ISSUE("Issue", Icons.AutoMirrored.Outlined.NoteAdd),
    HISTORY("History", Icons.Outlined.History),
    SETTINGS("Setup", Icons.Outlined.Tune),
}

class MainActivity : ComponentActivity() {
    private var sharedLinkState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ArmorStore.init(applicationContext)
        extractSharedText(intent)
        val settingsStore = SettingsStore(applicationContext)
        val supabaseService = SupabaseService(settingsStore)
        setContent {
            GrowHazTheme {
                GrowHazVerifyApp(
                    settingsStore = settingsStore,
                    supabase = supabaseService,
                    sharedLink = sharedLinkState.value,
                    onSharedLinkConsumed = { sharedLinkState.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractSharedText(intent)
    }

    private fun extractSharedText(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                sharedLinkState.value = shared
            }
        }
    }
}

@Composable
private fun GrowHazVerifyApp(
    settingsStore: SettingsStore,
    supabase: SupabaseService,
    sharedLink: String?,
    onSharedLinkConsumed: () -> Unit,
) {
    var session by remember { mutableStateOf(settingsStore.loadSession()) }
    var guestArmorMode by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(settingsStore.loadSettings()) }
    var currentTab by remember { mutableStateOf(if (!sharedLink.isNullOrBlank()) AppTab.ARMOR else AppTab.VERIFY) }

    if (session == null && !guestArmorMode && sharedLink.isNullOrBlank()) {
        AuthScreen(
            supabase = supabase,
            onAuthenticated = {
                session = it
                guestArmorMode = false
            },
            onOpenArmorOffline = {
                guestArmorMode = true
                currentTab = AppTab.ARMOR
            },
        )
        return
    }

    val activeTab = if (!sharedLink.isNullOrBlank()) AppTab.ARMOR else currentTab

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            Surface(color = Color.White, shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 42.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = GhNavy, fontWeight = FontWeight.Black)) {
                                append("GROW")
                            }
                            withStyle(SpanStyle(color = GhPink, fontWeight = FontWeight.Black)) {
                                append("HAZ")
                            }
                            withStyle(SpanStyle(color = GhNavy, fontWeight = FontWeight.Bold)) {
                                append(if (activeTab == AppTab.ARMOR) " ARMOR" else " VERIFY")
                            }
                        },
                        fontSize = 18.sp,
                        letterSpacing = 0.8.sp,
                    )
                    Box(
                        modifier = Modifier
                            .background(if (activeTab == AppTab.ARMOR) GhPink else GhNavy, RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = if (activeTab == AppTab.ARMOR) "Mobile Shield" else "DB-First",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                AppTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (session == null && tab != AppTab.ARMOR) {
                                guestArmorMode = false
                            } else {
                                currentTab = tab
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = GhPink,
                            selectedTextColor = GhPink,
                            unselectedIconColor = GhMuted,
                            unselectedTextColor = GhMuted,
                            indicatorColor = Color(0xFFFDF2F8),
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (activeTab) {
                AppTab.VERIFY -> VerifyScreen(settings = settings, supabase = supabase)
                AppTab.ARMOR -> ArmorScreen(
                    sharedLinkInput = sharedLink,
                    onSharedLinkConsumed = onSharedLinkConsumed,
                )
                AppTab.ISSUE -> IssueScreen(settings = settings, supabase = supabase)
                AppTab.HISTORY -> HistoryScreen(supabase = supabase)
                AppTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    userEmail = session?.email.orEmpty(),
                    onSave = { next ->
                        settingsStore.saveSettings(next)
                        settings = next
                    },
                    onSignOut = {
                        settingsStore.clearSession()
                        session = null
                        guestArmorMode = false
                    },
                )
            }
        }
    }
}
