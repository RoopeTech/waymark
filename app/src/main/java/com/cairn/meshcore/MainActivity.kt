package com.cairn.meshcore

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.cairn.meshcore.ui.screens.*
import com.cairn.meshcore.ui.theme.CairnTheme
import com.cairn.meshcore.ui.theme.LocalCairnPalette

private enum class ProtocolMode(val label: String) {
    MESHCORE("MeshCore"),
    MESHTASTIC("Meshtastic")
}

private enum class CairnTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    CHATS("Chats", Icons.Default.Chat),
    NODES("Nodes", Icons.Default.Hub),
    SPECTRUM("Spectrum", Icons.Default.GraphicEq),
    MAP("Map", Icons.Default.Map)
}

private sealed interface SubScreen {
    data class Conversation(val convId: String, val title: String) : SubScreen
    data class NodeDetail(val pubKeyHex: String) : SubScreen
    data object Settings : SubScreen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val app = application as CairnApplication
        val repository = app.repository
        val meshtasticRepository = app.meshtasticRepository
        repository.autoConnectLastDevice()

        setContent {
            val prefs by repository.preferences.collectAsState()
            val unreadCounts by repository.unreadCounts.collectAsState()
            val totalUnread = unreadCounts.values.sum()

            var protocolMode by remember { mutableStateOf(ProtocolMode.MESHCORE) }
            var selectedTab by remember { mutableStateOf(CairnTab.HOME) }
            val subScreenStack = remember { mutableStateListOf<SubScreen>() }
            var showConnectSheet by remember { mutableStateOf(false) }
            var compassTargetKey by remember { mutableStateOf<String?>(null) }

            BackHandler(
                enabled = showConnectSheet || subScreenStack.isNotEmpty() || selectedTab != CairnTab.HOME || protocolMode != ProtocolMode.MESHCORE
            ) {
                when {
                    showConnectSheet -> showConnectSheet = false
                    subScreenStack.isNotEmpty() -> subScreenStack.removeAt(subScreenStack.lastIndex)
                    protocolMode == ProtocolMode.MESHTASTIC -> protocolMode = ProtocolMode.MESHCORE
                    selectedTab != CairnTab.HOME -> {
                        compassTargetKey = null
                        selectedTab = CairnTab.HOME
                    }
                }
            }

            CairnTheme(mode = prefs.themeMode) {
                val p = LocalCairnPalette.current

                val activeSub = subScreenStack.lastOrNull()
                if (activeSub != null) {
                    when (activeSub) {
                        is SubScreen.Conversation -> ConversationScreen(
                            repository = repository,
                            conversationId = activeSub.convId,
                            title = activeSub.title,
                            onBack = { subScreenStack.removeAt(subScreenStack.lastIndex) }
                        )
                        is SubScreen.NodeDetail -> NodeDetailScreen(
                            repository = repository,
                            pubKeyHex = activeSub.pubKeyHex,
                            onBack = { subScreenStack.removeAt(subScreenStack.lastIndex) },
                            onOpenChat = { cid, title ->
                                subScreenStack.add(SubScreen.Conversation(cid, title))
                            },
                            onOpenCompass = { key ->
                                compassTargetKey = key
                                subScreenStack.clear()
                                selectedTab = CairnTab.MAP
                            }
                        )
                        is SubScreen.Settings -> SettingsScreen(
                            repository = repository,
                            onOpenConnect = { showConnectSheet = true },
                            onBack = { subScreenStack.removeAt(subScreenStack.lastIndex) }
                        )
                    }
                } else {
                    Scaffold(
                        containerColor = p.bg,
                        topBar = {
                            Surface(color = p.surface) {
                                TabRow(
                                    selectedTabIndex = protocolMode.ordinal,
                                    modifier = Modifier.statusBarsPadding(),
                                    containerColor = p.surface,
                                    contentColor = if (protocolMode == ProtocolMode.MESHCORE) p.accent else p.secondary
                                ) {
                                    ProtocolMode.entries.forEach { mode ->
                                        Tab(
                                            selected = protocolMode == mode,
                                            onClick = { protocolMode = mode },
                                            text = {
                                                Text(
                                                    text = mode.label,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        },
                        bottomBar = {
                            if (protocolMode == ProtocolMode.MESHCORE) {
                                NavigationBar(containerColor = p.surface) {
                                    CairnTab.entries.forEach { tab ->
                                        NavigationBarItem(
                                            selected = selectedTab == tab,
                                            onClick = {
                                                if (tab != CairnTab.MAP) compassTargetKey = null
                                                selectedTab = tab
                                            },
                                            icon = {
                                                if (tab == CairnTab.CHATS && totalUnread > 0) {
                                                    BadgedBox(
                                                        badge = {
                                                            Badge(containerColor = p.accent, contentColor = p.bg) {
                                                                Text("$totalUnread")
                                                            }
                                                        }
                                                    ) {
                                                        Icon(tab.icon, contentDescription = tab.label)
                                                    }
                                                } else {
                                                    Icon(tab.icon, contentDescription = tab.label)
                                                }
                                            },
                                            label = {
                                                Text(
                                                    tab.label,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    fontSize = androidx.compose.ui.unit.TextUnit(9.5f, androidx.compose.ui.unit.TextUnitType.Sp)
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = p.accent,
                                                selectedTextColor = p.accent,
                                                unselectedIconColor = p.textSecondary,
                                                unselectedTextColor = p.textSecondary,
                                                indicatorColor = p.accent.copy(alpha = 0.14f)
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            if (protocolMode == ProtocolMode.MESHTASTIC) {
                                MeshtasticAreaScreen(repository = meshtasticRepository)
                            } else {
                                when (selectedTab) {
                                    CairnTab.HOME -> HomeScreen(
                                        repository = repository,
                                        onOpenConnect = { showConnectSheet = true },
                                        onOpenChats = { selectedTab = CairnTab.CHATS },
                                        onOpenNodes = { selectedTab = CairnTab.NODES },
                                        onOpenSpectrum = { selectedTab = CairnTab.SPECTRUM },
                                        onOpenMap = { selectedTab = CairnTab.MAP },
                                        onOpenSettings = { subScreenStack.add(SubScreen.Settings) }
                                    )
                                    CairnTab.CHATS -> ChatsScreen(
                                        repository = repository,
                                        onOpenConversation = { cid, title ->
                                            subScreenStack.add(SubScreen.Conversation(cid, title))
                                        }
                                    )
                                    CairnTab.NODES -> NodesScreen(
                                        repository = repository,
                                        onOpenNodeDetail = { contact ->
                                            subScreenStack.add(SubScreen.NodeDetail(contact.publicKeyHex))
                                        }
                                    )
                                    CairnTab.SPECTRUM -> SpectrumScreen(repository = repository)
                                    CairnTab.MAP -> MapCompassScreen(
                                        repository = repository,
                                        initialCompassTargetKey = compassTargetKey
                                    )
                                }
                            }
                        }
                    }
                }

                if (showConnectSheet) {
                    ConnectSheet(
                        repository = repository,
                        onDismiss = { showConnectSheet = false }
                    )
                }
            }
        }
    }
}
