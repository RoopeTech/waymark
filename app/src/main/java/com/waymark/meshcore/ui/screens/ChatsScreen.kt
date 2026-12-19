package com.waymark.meshcore.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.model.NodeType
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.components.QrScannerDialog
import com.waymark.meshcore.ui.components.formatRelativeTime
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette

private data class ChatThreadItem(
    val conversationId: String,
    val title: String,
    val subtitle: String,
    val isChannel: Boolean,
    val isRoom: Boolean,
    val isMuted: Boolean,
    val unread: Int,
    val lastTimestamp: Long
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    repository: WaymarkRepository,
    onOpenConversation: (conversationId: String, title: String) -> Unit
) {
    val p = LocalWaymarkPalette.current
    val channels by repository.channels.collectAsState()
    val contacts by repository.contacts.collectAsState()
    val messages by repository.messages.collectAsState()
    val unreadCounts by repository.unreadCounts.collectAsState()
    val muted by repository.mutedConversations.collectAsState()

    var showJoinDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var chatFilter by remember { mutableStateOf("All") }

    val threads = remember(channels, contacts, messages, unreadCounts, muted, searchQuery, chatFilter) {
        val list = mutableListOf<ChatThreadItem>()

        channels.filter { !it.isEmpty }.forEach { ch ->
            val cid = "ch:${ch.index}"
            val last = messages.lastOrNull { it.conversationId == cid }
            list.add(
                ChatThreadItem(
                    conversationId = cid,
                    title = if (ch.isPublic) "#Public" else ch.name.ifEmpty { "Channel ${ch.index}" },
                    subtitle = last?.let { "${it.senderName}: ${it.text}" } ?: "Channel ${ch.index}",
                    isChannel = true,
                    isRoom = false,
                    isMuted = muted.contains(cid),
                    unread = unreadCounts[cid] ?: 0,
                    lastTimestamp = last?.timestampSec ?: 0L
                )
            )
        }

        contacts.filter { !it.isBlocked && (it.nodeType == NodeType.CHAT || it.nodeType == NodeType.ROOM) }
            .forEach { c ->
                val prefix = c.publicKeyHex.take(12).lowercase()
                val cid = "dm:$prefix"
                val last = messages.lastOrNull { it.conversationId == cid }
                if (last != null || c.isFavorite || c.nodeType == NodeType.ROOM) {
                    list.add(
                        ChatThreadItem(
                            conversationId = cid,
                            title = c.name,
                            subtitle = last?.text ?: if (c.nodeType == NodeType.ROOM) "Room Server" else "Direct Message",
                            isChannel = false,
                            isRoom = c.nodeType == NodeType.ROOM,
                            isMuted = muted.contains(cid),
                            unread = unreadCounts[cid] ?: 0,
                            lastTimestamp = last?.timestampSec ?: c.lastAdvertTimestamp
                        )
                    )
                }
            }

        list.filter { item ->
            val matchesFilter = when (chatFilter) {
                "Unread" -> item.unread > 0
                "Channels" -> item.isChannel
                "Direct" -> !item.isChannel && !item.isRoom
                "Rooms" -> item.isRoom
                else -> true
            }
            val matchesSearch = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.subtitle.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesSearch
        }.sortedWith(
            compareByDescending<ChatThreadItem> { it.conversationId == "ch:0" }
                .thenByDescending { it.unread > 0 }
                .thenByDescending { it.lastTimestamp }
        )
    }

    Scaffold(
        containerColor = p.bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showJoinDialog = true },
                containerColor = p.accent,
                contentColor = p.bg
            ) {
                Icon(Icons.Default.Add, contentDescription = "Join Channel")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text(
                text = "Chats",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = p.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search chats...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("All", "Unread", "Channels", "Direct", "Rooms").forEach { f ->
                    FilterChip(
                        selected = chatFilter == f,
                        onClick = { chatFilter = f },
                        label = { Text(f, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(threads, key = { it.conversationId }) { item ->
                    WaymarkCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { onOpenConversation(item.conversationId, item.title) },
                                onLongClick = { repository.toggleMuteConversation(item.conversationId) }
                            )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    item.isChannel -> p.accent.copy(alpha = 0.16f)
                                    item.isRoom -> p.warning.copy(alpha = 0.16f)
                                    else -> p.secondary.copy(alpha = 0.16f)
                                },
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when {
                                            item.isChannel -> Icons.Default.Tag
                                            item.isRoom -> Icons.Default.Forum
                                            else -> Icons.Default.Person
                                        },
                                        contentDescription = null,
                                        tint = when {
                                            item.isChannel -> p.accent
                                            item.isRoom -> p.warning
                                            else -> p.secondary
                                        }
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = item.title,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.isMuted) {
                                        Spacer(Modifier.width(6.dp))
                                        Icon(
                                            Icons.Default.NotificationsOff,
                                            contentDescription = "Muted",
                                            tint = p.textSecondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = item.subtitle,
                                    fontSize = 13.sp,
                                    color = p.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                if (item.lastTimestamp > 0) {
                                    Text(
                                        text = formatRelativeTime(item.lastTimestamp),
                                        fontSize = 11.sp,
                                        color = p.textSecondary
                                    )
                                }
                                if (item.unread > 0) {
                                    Spacer(Modifier.height(4.dp))
                                    Badge(containerColor = p.accent, contentColor = p.bg) {
                                        Text("${item.unread}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showJoinDialog) {
        JoinChannelDialog(
            onDismiss = { showJoinDialog = false },
            onJoinHashtag = { name ->
                repository.joinHashtagChannel(name)
                showJoinDialog = false
            },
            onCreatePrivate = { name ->
                repository.joinPrivateChannel(name)
                showJoinDialog = false
            },
            onQrScanned = { raw ->
                repository.importQrPayload(raw)
                showJoinDialog = false
            }
        )
    }
}

@Composable
private fun JoinChannelDialog(
    onDismiss: () -> Unit,
    onJoinHashtag: (String) -> Unit,
    onCreatePrivate: (String) -> Unit,
    onQrScanned: (String) -> Unit
) {
    var channelName by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }

    if (showScanner) {
        QrScannerDialog(
            title = "Scan Channel QR",
            onResult = { raw ->
                showScanner = false
                onQrScanned(raw)
            },
            onDismiss = { showScanner = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isPrivate) "Create Private Channel" else "Join Hashtag Channel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isPrivate,
                        onClick = { isPrivate = false },
                        label = { Text("#Hashtag") }
                    )
                    FilterChip(
                        selected = isPrivate,
                        onClick = { isPrivate = true },
                        label = { Text("Private (16B Key)") }
                    )
                }
                OutlinedTextField(
                    value = channelName,
                    onValueChange = { channelName = it },
                    label = { Text(if (isPrivate) "Channel Name" else "#topic") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { showScanner = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan Channel QR")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (channelName.isNotBlank()) {
                        if (isPrivate) onCreatePrivate(channelName.trim())
                        else onJoinHashtag(channelName.trim())
                    }
                }
            ) {
                Text(if (isPrivate) "Create" else "Join")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
