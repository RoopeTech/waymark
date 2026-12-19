package com.waymark.meshcore.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.model.MeshMessage
import com.waymark.meshcore.model.MessageStatus
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.components.formatTimestamp
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ConversationScreen(
    repository: WaymarkRepository,
    conversationId: String,
    title: String,
    onBack: () -> Unit
) {
    val p = LocalWaymarkPalette.current
    val allMessages by repository.messages.collectAsState()
    val contacts by repository.contacts.collectAsState()
    val prefs by repository.preferences.collectAsState()
    val muted by repository.mutedConversations.collectAsState()
    val statusBanner by repository.statusBanner.collectAsState()
    val connState by repository.connectionState.collectAsState()

    val isChannel = conversationId.startsWith("ch:")
    val channelIdx = if (isChannel) conversationId.removePrefix("ch:").toIntOrNull() ?: 0 else -1
    val dmPrefix = if (!isChannel) conversationId.removePrefix("dm:") else ""
    val dmContact = remember(contacts, dmPrefix) {
        contacts.firstOrNull { it.publicKeyHex.startsWith(dmPrefix, ignoreCase = true) }
    }

    val threadMessages = remember(allMessages, conversationId) {
        allMessages.filter { it.conversationId == conversationId }
    }

    var draft by remember { mutableStateOf("") }
    var selectedMessageForPath by remember { mutableStateOf<MeshMessage?>(null) }
    var selectedMessageForReaction by remember { mutableStateOf<MeshMessage?>(null) }
    val listState = rememberLazyListState()

    DisposableEffect(conversationId) {
        repository.setActiveConversation(conversationId)
        onDispose { repository.setActiveConversation(null) }
    }

    LaunchedEffect(threadMessages.size) {
        if (threadMessages.isNotEmpty()) {
            listState.animateScrollToItem(threadMessages.size - 1)
        }
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            text = if (isChannel) "Channel $channelIdx" else (dmContact?.shortId ?: dmPrefix.uppercase()),
                            fontSize = 11.sp,
                            color = p.textSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { repository.toggleMuteConversation(conversationId) }) {
                        Icon(
                            if (muted.contains(conversationId)) Icons.Default.NotificationsOff else Icons.Default.Notifications,
                            contentDescription = "Mute"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = p.surface,
                    titleContentColor = p.textPrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(threadMessages, key = { it.id }) { msg ->
                    val align = if (msg.isOutgoing) Alignment.End else Alignment.Start
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = align
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (msg.isOutgoing) p.accent.copy(alpha = 0.18f) else p.surface,
                            modifier = Modifier
                                .widthIn(max = 310.dp)
                                .combinedClickable(
                                    onClick = {
                                        if (msg.status == MessageStatus.FAILED) {
                                            repository.retryMessage(msg)
                                        } else {
                                            selectedMessageForPath = msg
                                        }
                                    },
                                    onLongClick = { selectedMessageForReaction = msg }
                                )
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                if (!msg.isOutgoing) {
                                    Text(
                                        text = msg.senderName,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.accent
                                    )
                                    Spacer(Modifier.height(2.dp))
                                }
                                Text(
                                    text = msg.text,
                                    fontSize = 14.sp,
                                    color = p.textPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = formatTimestamp(msg.timestampSec, prefs.use24HourClock),
                                        fontSize = 10.sp,
                                        color = p.textSecondary
                                    )
                                    if (msg.snrDb != null) {
                                        Text(
                                            text = "SNR ${"%.1f".format(msg.snrDb)} dB",
                                            fontSize = 10.sp,
                                            color = p.secondary
                                        )
                                    }
                                    if (msg.isOutgoing) {
                                        val (icon, tint) = when (msg.status) {
                                            MessageStatus.SENDING -> Icons.Default.Schedule to p.textSecondary
                                            MessageStatus.SENT -> Icons.Default.Done to p.textSecondary
                                            MessageStatus.DELIVERED -> Icons.Default.DoneAll to p.accent
                                            MessageStatus.FAILED -> Icons.Default.ErrorOutline to p.danger
                                        }
                                        Icon(icon, contentDescription = msg.status.name, tint = tint, modifier = Modifier.size(13.dp))
                                        if (msg.status == MessageStatus.FAILED) {
                                            Text("Tap to retry", fontSize = 10.sp, color = p.danger, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        if (msg.reactions.isNotEmpty()) {
                            Row(
                                modifier = Modifier.padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                msg.reactions.forEach { (emoji, count) ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = p.surfaceElevated
                                    ) {
                                        Text(
                                            text = if (count > 1) "$emoji $count" else emoji,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick Replies Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                prefs.quickReplies.forEach { qr ->
                    AssistChip(
                        onClick = { draft = if (draft.isBlank()) qr else "$draft $qr" },
                        label = { Text(qr, fontSize = 11.sp) }
                    )
                }
            }

            // Composer Bar with 133-char byte/chunk counter
            Surface(color = p.surface, tonalElevation = 2.dp) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    val chunks = MeshCoreProtocol.splitMessageIntoChunks(draft).size
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${draft.length}/${MeshCoreProtocol.MAX_MSG_CHARS} chars" +
                                if (chunks > 1) " ($chunks parts)" else "",
                            fontSize = 11.sp,
                            color = if (draft.length > MeshCoreProtocol.MAX_MSG_CHARS) p.warning else p.textSecondary
                        )
                        if (connState != com.waymark.meshcore.model.ConnectionState.CONNECTED && statusBanner != null) {
                            Text(
                                text = statusBanner ?: "",
                                fontSize = 11.sp,
                                color = p.danger,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text("Message...") },
                            maxLines = 4,
                            modifier = Modifier.weight(1f)
                        )
                        FilledIconButton(
                            onClick = {
                                val text = draft.trim()
                                if (text.isNotEmpty()) {
                                    if (isChannel) {
                                        repository.sendChannelMessage(channelIdx, text)
                                    } else if (dmContact != null) {
                                        repository.sendDirectMessage(dmContact, text)
                                    }
                                    draft = ""
                                }
                            },
                            enabled = draft.isNotBlank() && (isChannel || dmContact != null),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = p.accent)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = p.bg)
                        }
                    }
                }
            }
        }
    }

    // Message Path & RF Details Sheet
    selectedMessageForPath?.let { msg ->
        ModalBottomSheet(
            onDismissRequest = { selectedMessageForPath = null },
            containerColor = p.bg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Message Path & Details", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Sender: ${msg.senderName}", color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Route: ${if (msg.isFlood) "Flood" else "${msg.pathLen and 0x3F} hop(s)"}",
                        color = p.textSecondary,
                        fontSize = 13.sp
                    )
                    msg.snrDb?.let {
                        Text("Signal SNR: ${"%.2f".format(it)} dB", color = p.accent, fontSize = 13.sp)
                    }
                    Text("Status: ${msg.status.name}", color = p.textSecondary, fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Long-press / Action Grid Sheet (WaymarkOS 1.5 style: Copy, Retry, React + Details, Heard Via, Path)
    val clipboard = LocalClipboardManager.current
    selectedMessageForReaction?.let { msg ->
        ModalBottomSheet(
            onDismissRequest = { selectedMessageForReaction = null },
            containerColor = p.bg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Message Actions", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("👍", "❤️", "😂", "🔥", "👀", "✅").forEach { emoji ->
                        FilledTonalIconButton(
                            onClick = {
                                repository.addReaction(msg.id, emoji)
                                selectedMessageForReaction = null
                            }
                        ) {
                            Text(emoji, fontSize = 18.sp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(msg.text))
                            selectedMessageForReaction = null
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy")
                    }
                    if (msg.status == MessageStatus.FAILED) {
                        Button(
                            onClick = {
                                repository.retryMessage(msg)
                                selectedMessageForReaction = null
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                        ) {
                            Text("Retry Send")
                        }
                    }
                }
                WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Details & Path", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("From: ${msg.senderName}", fontSize = 12.sp, color = p.textSecondary)
                    Text(
                        "Heard Via: ${if (msg.isFlood) "Flood" else "${msg.pathLen and 0x3F} hop(s)"}",
                        fontSize = 12.sp,
                        color = p.textSecondary
                    )
                    msg.snrDb?.let {
                        Text("Signal SNR: ${"%.2f".format(it)} dB", fontSize = 12.sp, color = p.accent)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
