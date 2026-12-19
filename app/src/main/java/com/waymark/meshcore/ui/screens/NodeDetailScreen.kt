package com.waymark.meshcore.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.model.NodeType
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.ui.components.*
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeDetailScreen(
    repository: WaymarkRepository,
    pubKeyHex: String,
    onBack: () -> Unit,
    onOpenChat: (conversationId: String, title: String) -> Unit,
    onOpenCompass: (pubKeyHex: String) -> Unit
) {
    val p = LocalWaymarkPalette.current
    val contacts by repository.contacts.collectAsState()
    val selfInfo by repository.selfInfo.collectAsState()
    val phoneLoc by repository.phoneLocation.collectAsState()
    val prefs by repository.preferences.collectAsState()
    val repeaterStatuses by repository.repeaterStatuses.collectAsState()
    val telemetryByNode by repository.telemetryByNode.collectAsState()
    val loginStates by repository.repeaterLoginState.collectAsState()
    val cliOutputs by repository.cliOutputs.collectAsState()
    val traceResult by repository.lastTraceResult.collectAsState()

    val contact = contacts.firstOrNull { it.publicKeyHex == pubKeyHex } ?: run {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val prefix = contact.publicKeyHex.take(12).lowercase()
    val status = repeaterStatuses[prefix]
    val telemetry = telemetryByNode[prefix].orEmpty()
    val cliLog = cliOutputs[prefix].orEmpty()

    var showQr by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var cliCmd by remember { mutableStateOf("") }

    val refLat = phoneLoc?.first ?: selfInfo.advLat
    val refLon = phoneLoc?.second ?: selfInfo.advLon

    Scaffold(
        containerColor = p.bg,
        topBar = {
            TopAppBar(
                title = { Text(contact.name, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { repository.toggleFavoriteContact(contact.publicKeyHex) }) {
                        Icon(
                            if (contact.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Favorite",
                            tint = if (contact.isFavorite) p.warning else p.textSecondary
                        )
                    }
                    IconButton(onClick = { showQr = true }) {
                        Icon(Icons.Default.QrCode2, contentDescription = "QR Code")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.surface, titleContentColor = p.textPrimary)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Identity Card
            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NodeTypeBadge(contact.nodeType)
                    Text(
                        text = "Heard ${formatRelativeTime(contact.lastAdvertTimestamp)}",
                        fontSize = 12.sp,
                        color = p.textSecondary
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = contact.publicKeyHex.uppercase(),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = p.textSecondary
                )
                Spacer(Modifier.height(8.dp))
                val distBearing = if (contact.hasValidLocation && (refLat != 0.0 || refLon != 0.0)) {
                    val d = MeshCoreProtocol.distanceMeters(refLat, refLon, contact.latitude, contact.longitude)
                    val b = MeshCoreProtocol.bearingDegrees(refLat, refLon, contact.latitude, contact.longitude)
                    "${formatDistance(d, prefs.useImperialUnits)} • ${b.toInt()}° • Grid ${MeshCoreProtocol.toMaidenhead(contact.latitude, contact.longitude)}"
                } else {
                    "No GPS coordinates"
                }
                Text(distBearing, fontSize = 13.sp, color = p.accent, fontWeight = FontWeight.SemiBold)
            }

            // Primary Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onOpenChat("dm:$prefix", contact.name) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                ) {
                    Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Message")
                }
                OutlinedButton(
                    onClick = { onOpenCompass(contact.publicKeyHex) },
                    enabled = contact.hasValidLocation,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Compass")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { repository.tracePathTo(contact) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Trace Path", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { repository.requestTelemetry(contact) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Telemetry", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { repository.resetContactPath(contact.publicKeyHex) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reset Path", fontSize = 12.sp)
                }
            }

            // Trace Path Result
            traceResult?.let { tr ->
                WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Last Path Trace", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (tr.pathHashes.isEmpty()) "Direct (0 hops) • Final SNR ${tr.finalSnrDb} dB"
                        else "Hops: ${tr.pathHashes.joinToString(" → ")} • Final SNR ${tr.finalSnrDb} dB",
                        fontSize = 12.sp,
                        color = p.accent
                    )
                }
            }

            // CayenneLPP Telemetry Readings
            if (telemetry.isNotEmpty()) {
                WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Telemetry (CayenneLPP)", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    telemetry.forEach { t ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${t.typeName} (ch${t.channel})", fontSize = 13.sp, color = p.textSecondary)
                            Text(t.valueDisplay, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
                        }
                    }
                }
            }

            // Repeater / Room Server Admin Section
            if (contact.nodeType == NodeType.REPEATER || contact.nodeType == NodeType.ROOM) {
                WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Repeater / Room Admin", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 15.sp)
                    loginStates["last"]?.let {
                        Text(it, fontSize = 12.sp, color = p.accent)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Admin Password") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { repository.loginRepeater(contact, password) }) {
                            Text("Login")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { repository.requestRepeaterStatus(contact) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = p.secondary)
                        ) {
                            Text("Fetch Status", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { repository.sendRemoteCliCommand(contact, "clock sync") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Sync Clock", fontSize = 12.sp)
                        }
                    }

                    status?.let { st ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Battery: ${st.batteryMv} mV • Queue: ${st.txQueueLen} • Up: ${formatUptime(st.uptimeSec)}",
                            fontSize = 12.sp,
                            color = p.textPrimary
                        )
                        Text(
                            "Noise Floor: ${st.noiseFloorDbm} dBm • Last RSSI: ${st.lastRssiDbm} dBm",
                            fontSize = 12.sp,
                            color = p.textSecondary
                        )
                        Text(
                            "RX: ${st.packetsRecv} (F:${st.recvFlood}/D:${st.recvDirect}) • TX: ${st.packetsSent}",
                            fontSize = 12.sp,
                            color = p.textSecondary
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Text("Remote CLI", fontWeight = FontWeight.SemiBold, color = p.textPrimary, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("ver", "clock", "neighbors", "get freq").forEach { preset ->
                            AssistChip(
                                onClick = { repository.sendRemoteCliCommand(contact, preset) },
                                label = { Text(preset, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = cliCmd,
                            onValueChange = { cliCmd = it },
                            placeholder = { Text("CLI command...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = {
                            repository.sendRemoteCliCommand(contact, cliCmd)
                            cliCmd = ""
                        }) {
                            Text("Run")
                        }
                    }
                    if (cliLog.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = p.bg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = cliLog.takeLast(12).joinToString("\n"),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = p.accent,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            }

            // Danger / Block Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { repository.toggleBlockContact(contact.publicKeyHex) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        if (contact.isBlocked) "Unblock Node" else "Block Node",
                        color = p.warning
                    )
                }
                OutlinedButton(
                    onClick = {
                        repository.removeContact(contact.publicKeyHex)
                        onBack()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Remove", color = p.danger)
                }
            }
        }
    }

    if (showQr) {
        val qrUri = "meshcore://${contact.publicKeyHex}?name=${contact.name}"
        val bmp = remember(qrUri) { generateQrBitmap(qrUri, 512) }
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text("Share Contact QR") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    bmp?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = "Contact QR",
                            modifier = Modifier.size(220.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(contact.shortId, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { showQr = false }) { Text("Done") }
            }
        )
    }
}
