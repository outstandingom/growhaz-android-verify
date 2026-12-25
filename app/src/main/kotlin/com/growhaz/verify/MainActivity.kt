package com.growhaz.verify

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.growhaz.verify.armor.ArmorStore
import com.growhaz.verify.data.SettingsStore
import com.growhaz.verify.data.SupabaseService
import com.growhaz.verify.ui.screens.ArmorScreen
import com.growhaz.verify.ui.screens.AuthScreen
import com.growhaz.verify.ui.screens.IssueScreen
import com.growhaz.verify.ui.screens.OverviewScreen
import com.growhaz.verify.ui.screens.ProfileScreen
import com.growhaz.verify.ui.screens.SplashScreen
import com.growhaz.verify.ui.screens.VerifyScreen
import com.growhaz.verify.ui.theme.GhMuted
import com.growhaz.verify.ui.theme.GhNavy
import com.growhaz.verify.ui.theme.GhPink
import com.growhaz.verify.ui.theme.GhRed
import com.growhaz.verify.ui.theme.GhRedBg
import com.growhaz.verify.ui.theme.GrowHazTheme

private enum class AppTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Outlined.Dashboard),
    ARMOR("Armor", Icons.Outlined.Shield),
    VERIFY("Verify", Icons.Outlined.DocumentScanner),
    ISSUE("Issue", Icons.AutoMirrored.Outlined.NoteAdd),
    PROFILE("Profile", Icons.Outlined.Person),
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
    var showSplash by remember { mutableStateOf(sharedLink.isNullOrBlank()) }
    var session by remember { mutableStateOf(settingsStore.loadSession()) }
    val settings = remember { settingsStore.loadSettings() }
    var currentTab by remember {
        mutableStateOf(if (!sharedLink.isNullOrBlank()) AppTab.ARMOR else AppTab.OVERVIEW)
    }
    var armorSubTab by remember { mutableIntStateOf(0) }
    var armorSubTabSignal by remember { mutableIntStateOf(0) }
    var showAccountDialog by remember { mutableStateOf(false) }

    if (showSplash && sharedLink.isNullOrBlank()) {
        SplashScreen(onFinished = { showSplash = false })
        return
    }

    val activeTab = if (!sharedLink.isNullOrBlank()) AppTab.ARMOR else currentTab

    if (showAccountDialog) {
        AlertDialog(
            onDismissRequest = { showAccountDialog = false },
            containerColor = Color.White,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.growhaz_logo),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                    )
                    Text("GrowHaz Account", fontSize = 16.sp, fontWeight = FontWeight.Black, color = GhNavy)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (session != null) "Signed in as ${session?.email.orEmpty()}" else "Not signed in. Mobile Armor works offline — sign in to view Profile reports, Verify & Issue.",
                        fontSize = 13.sp,
                        color = GhNavy,
                    )
                    if (session != null) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = {
                                showAccountDialog = false
                                settingsStore.clearSession()
                                session = null
                            },
                            border = BorderStroke(1.dp, GhRed.copy(alpha = 0.55f)),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = GhRedBg, contentColor = GhRed),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("  Sign Out", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = {
                                showAccountDialog = false
                                currentTab = AppTab.PROFILE
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Sign In / Profile", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAccountDialog = false }) {
                    Text("Close", color = GhNavy, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            Surface(color = Color.White, shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 8.dp, top = 42.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.growhaz_logo),
                            contentDescription = "GrowHaz Logo",
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = GhNavy, fontWeight = FontWeight.Black)) {
                                    append("GROW")
                                }
                                withStyle(SpanStyle(color = GhPink, fontWeight = FontWeight.Black)) {
                                    append("HAZ")
                                }
                                withStyle(SpanStyle(color = GhNavy, fontWeight = FontWeight.Bold)) {
                                    append(if (activeTab == AppTab.ARMOR || activeTab == AppTab.OVERVIEW) " ARMOR" else " VERIFY")
                                }
                            },
                            fontSize = 17.sp,
                            letterSpacing = 0.7.sp,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .background(if (activeTab == AppTab.ARMOR || activeTab == AppTab.OVERVIEW) GhPink else GhNavy, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = when (activeTab) {
                                    AppTab.OVERVIEW -> "Overview"
                                    AppTab.ARMOR -> "Mobile Shield"
                                    AppTab.PROFILE -> "My Reports"
                                    else -> "DB-First"
                                },
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        IconButton(onClick = { showAccountDialog = true }) {
                            Icon(
                                imageVector = Icons.Outlined.AccountCircle,
                                contentDescription = "Account",
                                tint = GhNavy,
                                modifier = Modifier.size(24.dp),
                            )
                        }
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
                        alwaysShowLabel = true,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = {
                            Text(
                                text = tab.label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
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
                AppTab.OVERVIEW -> OverviewScreen(
                    onOpenArmorSubTab = { sub ->
                        armorSubTab = sub
                        armorSubTabSignal++
                        currentTab = AppTab.ARMOR
                    },
                    onOpenVerify = { currentTab = AppTab.VERIFY },
                    onOpenIssue = { currentTab = AppTab.ISSUE },
                    onOpenProfile = { currentTab = AppTab.PROFILE },
                )
                AppTab.ARMOR -> ArmorScreen(
                    sharedLinkInput = sharedLink,
                    onSharedLinkConsumed = onSharedLinkConsumed,
                    initialSubTab = armorSubTab,
                    subTabSignal = armorSubTabSignal,
                )
                AppTab.VERIFY -> {
                    if (session == null) {
                        AuthScreen(
                            supabase = supabase,
                            onAuthenticated = { session = it },
                            onOpenArmorOffline = { currentTab = AppTab.ARMOR },
                        )
                    } else {
                        VerifyScreen(settings = settings, supabase = supabase)
                    }
                }
                AppTab.ISSUE -> {
                    if (session == null) {
                        AuthScreen(
                            supabase = supabase,
                            onAuthenticated = { session = it },
                            onOpenArmorOffline = { currentTab = AppTab.ARMOR },
                        )
                    } else {
                        IssueScreen(settings = settings, supabase = supabase)
                    }
                }
                AppTab.PROFILE -> {
                    if (session == null) {
                        AuthScreen(
                            supabase = supabase,
                            onAuthenticated = { session = it },
                            onOpenArmorOffline = { currentTab = AppTab.ARMOR },
                        )
                    } else {
                        ProfileScreen(
                            supabase = supabase,
                            onSignOut = {
                                settingsStore.clearSession()
                                session = null
                            },
                        )
                    }
                }
            }
        }
    }
}
