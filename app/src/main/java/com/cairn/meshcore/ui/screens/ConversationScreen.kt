package com.cairn.meshcore.ui.screens

import android.graphics.Color as AndroidColor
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
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.cairn.meshcore.data.CairnRepository
import com.cairn.meshcore.model.MeshMessage
import com.cairn.meshcore.model.MessageStatus
import com.cairn.meshcore.protocol.MeshCoreProtocol
import com.cairn.meshcore.ui.components.CairnCard
import com.cairn.meshcore.ui.components.formatDistance
import com.cairn.meshcore.ui.components.formatTimestamp
import com.cairn.meshcore.ui.theme.LocalCairnPalette
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ConversationScreen(
    repository: CairnRepository,
    conversationId: String,
    title: String,
    onBack: () -> Unit
) {
    val p = LocalCairnPalette.current
    val allMessages by repository.messages.collectAsState()
    val contacts by repository.contacts.collectAsState()
    val prefs by repository.preferences.collectAsState()
    val muted by repository.mutedConversations.collectAsState()
    val statusBanner by repository.statusBanner.collectAsState()
    val connState by repository.connectionState.collectAsState()
    val selfInfo by repository.selfInfo.collectAsState()
    val phoneLoc by repository.phoneLocation.collectAsState()
    val lastTrace by repository.lastTraceResult.collectAsState()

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
    var replyingToMessage by remember { mutableStateOf<MeshMessage?>(null) }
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

            // Composer Bar with Reply Banner & 133-char counter
            Surface(color = p.surface, tonalElevation = 2.dp) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    replyingToMessage?.let { replyMsg ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = p.surfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Replying to ${replyMsg.senderName}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.accent
                                    )
                                    Text(
                                        text = replyMsg.text,
                                        fontSize = 12.sp,
                                        color = p.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { replyingToMessage = null },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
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
                        if (connState != com.cairn.meshcore.model.ConnectionState.CONNECTED && statusBanner != null) {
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
                                val rawText = draft.trim()
                                if (rawText.isNotEmpty()) {
                                    val replyTarget = replyingToMessage
                                    val finalText = if (replyTarget != null && isChannel && !rawText.startsWith("@")) {
                                        "@${replyTarget.senderName} $rawText"
                                    } else {
                                        rawText
                                    }
                                    if (isChannel) {
                                        repository.sendChannelMessage(channelIdx, finalText)
                                    } else if (dmContact != null) {
                                        repository.sendDirectMessage(dmContact, finalText)
                                    }
                                    draft = ""
                                    replyingToMessage = null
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

    // Message Path & Map Trace Sheet
    selectedMessageForPath?.let { msg ->
        val senderContact = remember(contacts, msg) {
            contacts.firstOrNull { c ->
                (msg.senderKeyPrefix != null && c.publicKeyHex.startsWith(msg.senderKeyPrefix, ignoreCase = true)) ||
                    c.name.equals(msg.senderName, ignoreCase = true)
            }
        }
        val myLat = phoneLoc?.first ?: selfInfo.advLat
        val myLon = phoneLoc?.second ?: selfInfo.advLon
        val hasMyLoc = myLat != 0.0 || myLon != 0.0

        val hopContacts = remember(contacts, msg.pathHops) {
            msg.pathHops.mapNotNull { hopHash ->
                contacts.firstOrNull { it.publicKeyHex.startsWith(hopHash, ignoreCase = true) && it.hasValidLocation }
            }
        }

        val tracePoints = remember(senderContact, hopContacts, myLat, myLon, hasMyLoc) {
            buildList {
                if (senderContact != null && senderContact.hasValidLocation) {
                    add(senderContact.name to GeoPoint(senderContact.latitude, senderContact.longitude))
                }
                hopContacts.forEach { hc ->
                    add(hc.name to GeoPoint(hc.latitude, hc.longitude))
                }
                if (hasMyLoc) {
                    add(selfInfo.name to GeoPoint(myLat, myLon))
                }
            }
        }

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
                Text("Message Path & Map Trace", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)

                if (tracePoints.isNotEmpty()) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(14.dp)),
                        factory = { ctx ->
                            MapView(ctx).apply {
                                setTileSource(TileSourceFactory.MAPNIK)
                                setMultiTouchControls(true)
                                val center = tracePoints.first().second
                                controller.setZoom(11.5)
                                controller.setCenter(center)

                                tracePoints.forEach { (label, pt) ->
                                    overlays.add(
                                        Marker(this).apply {
                                            position = pt
                                            setTitle(label)
                                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                                        }
                                    )
                                }
                                if (tracePoints.size >= 2) {
                                    overlays.add(
                                        Polyline().apply {
                                            tracePoints.forEach { addPoint(it.second) }
                                            outlinePaint.color = AndroidColor.rgb(46, 230, 166)
                                            outlinePaint.strokeWidth = 6f
                                        }
                                    )
                                }
                            }
                        }
                    )
                }

                CairnCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Sender: ${msg.senderName}", color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Route: ${if (msg.isFlood) "Flood" else "${msg.pathLen and 0x3F} hop(s)"}",
                        color = p.textSecondary,
                        fontSize = 13.sp
                    )
                    if (senderContact != null && senderContact.hasValidLocation && hasMyLoc) {
                        val distM = MeshCoreProtocol.distanceMeters(myLat, myLon, senderContact.latitude, senderContact.longitude)
                        Text(
                            "Distance: ${formatDistance(distM, prefs.useImperialUnits)}",
                            color = p.accent,
                            fontSize = 13.sp
                        )
                    } else if (senderContact == null || !senderContact.hasValidLocation) {
                        Text("No GPS coordinates on file for ${msg.senderName}", color = p.textSecondary, fontSize = 12.sp)
                    }
                    msg.snrDb?.let {
                        Text("Signal SNR: ${"%.2f".format(it)} dB", color = p.accent, fontSize = 13.sp)
                    }
                    Text("Status: ${msg.status.name}", color = p.textSecondary, fontSize = 13.sp)
                }

                if (senderContact != null) {
                    Button(
                        onClick = { repository.tracePathTo(senderContact) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                    ) {
                        Icon(Icons.Default.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run Live Path Trace")
                    }
                }

                lastTrace?.let { tr ->
                    Text(
                        "Live Trace: ${if (tr.pathHashes.isEmpty()) "Direct" else tr.pathHashes.joinToString(" → ")} • SNR ${tr.finalSnrDb} dB",
                        fontSize = 12.sp,
                        color = p.accent
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Long-press / Action Grid Sheet (Reply, Copy, Retry, React + Details, Heard Via, Path)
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
                    Button(
                        onClick = {
                            replyingToMessage = msg
                            selectedMessageForReaction = null
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reply")
                    }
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
                            colors = ButtonDefaults.buttonColors(containerColor = p.danger)
                        ) {
                            Text("Retry")
                        }
                    }
                }
                CairnCard(modifier = Modifier.fillMaxWidth()) {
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
