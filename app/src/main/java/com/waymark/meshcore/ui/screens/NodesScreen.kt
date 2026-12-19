package com.waymark.meshcore.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import com.waymark.meshcore.model.Contact
import com.waymark.meshcore.model.NodeType
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.components.NodeTypeBadge
import com.waymark.meshcore.ui.components.QrScannerDialog
import com.waymark.meshcore.ui.components.formatDistance
import com.waymark.meshcore.ui.components.formatRelativeTime
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette

enum class NodeFilter(val label: String) {
    ALL("All"),
    COMPANIONS("Companions"),
    REPEATERS("Repeaters"),
    ROOMS("Rooms"),
    FAVORITES("Favorites"),
    BLOCKED("Blocked")
}

@Composable
fun NodesScreen(
    repository: WaymarkRepository,
    onOpenNodeDetail: (Contact) -> Unit
) {
    val p = LocalWaymarkPalette.current
    val contacts by repository.contacts.collectAsState()
    val selfInfo by repository.selfInfo.collectAsState()
    val phoneLoc by repository.phoneLocation.collectAsState()
    val prefs by repository.preferences.collectAsState()

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(NodeFilter.ALL) }
    var sortBy by remember { mutableStateOf("Recent") }
    var showQrScanner by remember { mutableStateOf(false) }
    var qrStatus by remember { mutableStateOf<String?>(null) }

    val refLat = phoneLoc?.first ?: selfInfo.advLat
    val refLon = phoneLoc?.second ?: selfInfo.advLon

    val filtered = remember(contacts, query, filter, sortBy, refLat, refLon) {
        val base = contacts.filter { c ->
            val matchesFilter = when (filter) {
                NodeFilter.ALL -> !c.isBlocked
                NodeFilter.COMPANIONS -> !c.isBlocked && c.nodeType == NodeType.CHAT
                NodeFilter.REPEATERS -> !c.isBlocked && c.nodeType == NodeType.REPEATER
                NodeFilter.ROOMS -> !c.isBlocked && c.nodeType == NodeType.ROOM
                NodeFilter.FAVORITES -> !c.isBlocked && c.isFavorite
                NodeFilter.BLOCKED -> c.isBlocked
            }
            val matchesQuery = query.isBlank() ||
                c.name.contains(query, ignoreCase = true) ||
                c.shortId.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }
        when (sortBy) {
            "Name" -> base.sortedWith(compareByDescending<Contact> { it.isFavorite }.thenBy { it.name.lowercase() })
            "Distance" -> base.sortedBy { c ->
                if (c.hasValidLocation && (refLat != 0.0 || refLon != 0.0)) {
                    MeshCoreProtocol.distanceMeters(refLat, refLon, c.latitude, c.longitude)
                } else Double.MAX_VALUE
            }
            else -> base.sortedWith(compareByDescending<Contact> { it.isFavorite }.thenByDescending { it.lastAdvertTimestamp })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Nodes", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Text("${contacts.size} known nodes", fontSize = 12.sp, color = p.textSecondary)
            }
            val sortOptions = listOf("Recent", "Name", "Distance")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { showQrScanner = true }) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Contact QR", tint = p.accent)
                }
                FilterChip(
                    selected = true,
                    onClick = {
                        val idx = sortOptions.indexOf(sortBy)
                        sortBy = sortOptions[(idx + 1) % sortOptions.size]
                    },
                    leadingIcon = { Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Sort: $sortBy", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search name or ID...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NodeFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label, fontSize = 12.sp) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.publicKeyHex }) { contact ->
                val distText = if (contact.hasValidLocation && (refLat != 0.0 || refLon != 0.0)) {
                    val m = MeshCoreProtocol.distanceMeters(refLat, refLon, contact.latitude, contact.longitude)
                    formatDistance(m, prefs.useImperialUnits)
                } else null

                WaymarkCard(
                    onClick = { onOpenNodeDetail(contact) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = contact.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                NodeTypeBadge(contact.nodeType)
                                if (contact.isFavorite) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = p.warning, modifier = Modifier.size(14.dp))
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = buildString {
                                    append(contact.shortId.take(8))
                                    append(" • ")
                                    append(if (contact.isFloodPath) "Flood" else "${contact.hopCount} hop")
                                    if (distText != null) append(" • $distText")
                                },
                                fontSize = 12.sp,
                                color = p.textSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = formatRelativeTime(contact.lastAdvertTimestamp),
                                fontSize = 11.sp,
                                color = p.textSecondary
                            )
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = p.textSecondary)
                        }
                    }
                }
            }
        }
    }

    if (showQrScanner) {
        QrScannerDialog(
            title = "Scan Contact QR",
            onResult = { code ->
                qrStatus = repository.importQrPayload(code)
                showQrScanner = false
            },
            onDismiss = { showQrScanner = false }
        )
    }

    qrStatus?.let { msg ->
        AlertDialog(
            onDismissRequest = { qrStatus = null },
            title = { Text("QR Import") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { qrStatus = null }) { Text("OK") } }
        )
    }
}
