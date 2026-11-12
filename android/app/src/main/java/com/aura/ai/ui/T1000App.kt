package com.aura.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import com.aura.ai.ui.chat.ChatScreen
import com.aura.ai.ui.finance.FinanceScreen
import com.aura.ai.ui.memory.MemoryScreen
import com.aura.ai.ui.settings.SettingsScreen
import com.aura.ai.ui.skills.SkillsScreen
import com.aura.ai.ui.trading.TradingScreen
import com.aura.ai.ui.browser.BrowserScreen
import com.aura.ai.ui.more.MoreScreen
import com.aura.ai.ui.builder.AppBuilderScreen
import com.aura.ai.ui.creations.CreationsScreen
import com.aura.ai.ui.music.MusicLibraryScreen
import com.aura.ai.ui.access.AssistantAccessScreen
import com.aura.ai.ui.dj.DjScreen
import com.aura.ai.ui.research.ResearchScreen
import com.aura.ai.agent.AgentScreen

private enum class Dest(val route: String, val label: String, val icon: ImageVector, val showInNav: Boolean = true) {
    Chat("chat", "Agent", Icons.Outlined.Forum),
    Finance("finance", "Finance", Icons.Outlined.AccountBalanceWallet),
    Builder("builder", "Build", Icons.Outlined.Build),
    Trading("trading", "Trading", Icons.Outlined.ShowChart),
    More("more", "More", Icons.Outlined.MoreHoriz),
    Browser("browser", "Browser", Icons.Outlined.Language, false),
    Skills("skills", "Skills", Icons.Outlined.AutoAwesome, false),
    Memory("memory", "Memory", Icons.Outlined.Memory, false),
    Settings("settings", "Settings", Icons.Outlined.Settings, false),
    Creations("creations", "Creations", Icons.Outlined.AutoAwesome, false),
    MusicLibrary("music_library", "Music Library", Icons.Outlined.AutoAwesome, false),
    AssistantAccess("assistant_access", "Assistant access", Icons.Outlined.Settings, false),
    Dj("dj", "DJ Auto-Pilot", Icons.Outlined.AutoAwesome, false),
    Research("research", "Research", Icons.Outlined.Language, false),
}

@Composable
fun T1000App(wakeRequest: Int = 0, wakeCommand: String? = null) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination

    LaunchedEffect(wakeRequest) {
        if (wakeRequest > 0) {
            nav.navigate(Dest.Chat.route) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Dest.entries.filter { it.showInNav }.forEach { dest ->
                    val selected = current?.hierarchy?.any { it.route == dest.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            nav.navigate(dest.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = {
                            Text(
                                dest.label,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Dest.Chat.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(Dest.Chat.route) {
                ChatScreen(wakeRequest, wakeCommand, onNavigateToScreen = { screen ->
                    val route = when (screen) {
                        AgentScreen.AGENT -> Dest.Chat.route
                        AgentScreen.FINANCE -> Dest.Finance.route
                        AgentScreen.BUILD -> Dest.Builder.route
                        AgentScreen.TRADING -> Dest.Trading.route
                        AgentScreen.MORE -> Dest.More.route
                        AgentScreen.BROWSER -> Dest.Browser.route
                        AgentScreen.SKILLS -> Dest.Skills.route
                        AgentScreen.MEMORY -> Dest.Memory.route
                        AgentScreen.SETTINGS -> Dest.Settings.route
                        AgentScreen.CREATIONS -> Dest.Creations.route
                        AgentScreen.MUSIC_LIBRARY -> Dest.MusicLibrary.route
                        AgentScreen.ASSISTANT_ACCESS -> Dest.AssistantAccess.route
                        AgentScreen.DJ -> Dest.Dj.route
                        AgentScreen.RESEARCH -> Dest.Research.route
                    }
                    nav.navigate(route) { launchSingleTop = true }
                })
            }
            composable(Dest.Finance.route) { FinanceScreen() }
            composable(Dest.Builder.route) { AppBuilderScreen() }
            composable(Dest.Browser.route) { BrowserScreen() }
            composable(Dest.Skills.route) { SkillsScreen() }
            composable(Dest.Memory.route) { MemoryScreen() }
            composable(Dest.Trading.route) { TradingScreen() }
            composable(Dest.Settings.route) { SettingsScreen() }
            composable(Dest.Creations.route) { CreationsScreen() }
            composable(Dest.MusicLibrary.route) { MusicLibraryScreen() }
            composable(Dest.AssistantAccess.route) { AssistantAccessScreen() }
            composable(Dest.Dj.route) { DjScreen() }
            composable(Dest.Research.route) { ResearchScreen() }
            composable(Dest.More.route) {
                MoreScreen(
                    onBrowser = { nav.navigate(Dest.Browser.route) },
                    onSkills = { nav.navigate(Dest.Skills.route) },
                    onMemory = { nav.navigate(Dest.Memory.route) },
                    onSettings = { nav.navigate(Dest.Settings.route) },
                    onCreations = { nav.navigate(Dest.Creations.route) },
                    onMusicLibrary = { nav.navigate(Dest.MusicLibrary.route) },
                    onAssistantAccess = { nav.navigate(Dest.AssistantAccess.route) },
                    onDj = { nav.navigate(Dest.Dj.route) },
                    onResearch = { nav.navigate(Dest.Research.route) },
                )
            }
        }
    }
}
