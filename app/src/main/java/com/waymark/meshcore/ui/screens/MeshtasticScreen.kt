package com.waymark.meshcore.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.meshtastic.MeshtasticProto
import com.waymark.meshcore.meshtastic.MeshtasticRepository
import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.components.ConnectionPill
import com.waymark.meshcore.ui.components.formatRelativeTime
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette

@Composable
fun MeshtasticAreaScreen(repository: MeshtasticRepository) {
    val p = LocalWaymarkPalette.current
    val connState by repository.connectionState.collectAsState()
    val statusBanner by repository.statusBanner.collectAsState()
    val nodes by repository.nodes.collectAsState()
    val channels by repository.channels.collectAsState()
    val messages by repository.messages.collectAsState()
    val myNodeNum by repository.myNodeNum.collectAsState()
    val bleDevices by repository.bleScanner.devices.collectAsState()
    val isScanning by repository.bleScanner.isScanning.collectAsState()
    val mqttConnected by repository.mqttClient.connected.collectAsState()
    val mqttStatus by repository.mqttClient.status.collectAsState()
    val mqttLog by repository.mqttLog.collectAsState()

    var subTab by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var tcpHost by remember { mutableStateOf("192.168.1.100") }

    var mqttEnabled by remember { mutableStateOf(true) }
    var mqttServer by remember { mutableStateOf("mqtt.meshtastic.org") }
    var mqttUser by remember { mutableStateOf("meshdev") }
    var mqttPass by remember { mutableStateOf("large4cats") }
    var mqttRoot by remember { mutableStateOf("msh/US") }
    var mqttEncrypt by remember { mutableStateOf(true) }
    var mqttProxy by remember { mutableStateOf(true) }

    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) repository.bleScanner.startScan()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Meshtastic Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("MESHTASTIC", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = p.secondary, letterSpacing = 1.5.sp)
                Text(
                    if (myNodeNum != 0L) "Node !%08x".format(myNodeNum) else (statusBanner ?: "Disconnected"),
                    fontSize = 11.sp,
                    color = p.textSecondary
                )
            }
            ConnectionPill(
                state = connState,
                label = when (connState) {
                    ConnectionState.CONNECTED -> "${nodes.size} nodes"
                    ConnectionState.SYNCING -> "Syncing..."
                    ConnectionState.CONNECTING -> "Connecting..."
                    else -> "Connect"
                },
                onClick = { subTab = 3 }
            )
        }

        Spacer(Modifier.height(8.dp))
        TabRow(selectedTabIndex = subTab, containerColor = p.surface, contentColor = p.secondary) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Chats", maxLines = 1, fontSize = 12.sp) })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Nodes (${nodes.size})", maxLines = 1, fontSize = 12.sp) })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("MQTT", maxLines = 1, fontSize = 12.sp) })
            Tab(selected = subTab == 3, onClick = { subTab = 3 }, text = { Text("Connect", maxLines = 1, fontSize = 12.sp) })
        }
        Spacer(Modifier.height(10.dp))

        when (subTab) {
            0 -> {
                // Meshtastic Chats (Channel 0 / LongFast)
                val primaryName = channels.firstOrNull()?.displayName ?: "LongFast"
                Text("Channel: $primaryName", fontSize = 12.sp, color = p.secondary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { "${it.id}-${it.timestampSec}" }) { msg ->
                        val sender = nodes.firstOrNull { it.nodeNum == msg.fromNodeNum }?.longName
                            ?: if (msg.isOutgoing) "You" else "!%08x".format(msg.fromNodeNum)
                        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(sender, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (msg.isOutgoing) p.accent else p.secondary)
                                msg.rxSnr?.let {
                                    Text("SNR ${"%.1f".format(it)} dB", fontSize = 10.sp, color = p.textSecondary)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(msg.text, fontSize = 14.sp, color = p.textPrimary)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().imePadding(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Send to $primaryName...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledIconButton(
                        onClick = {
                            repository.sendChannelMessage(0, draft)
                            draft = ""
                        },
                        enabled = draft.isNotBlank(),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = p.secondary)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = p.bg)
                    }
                }
            }

            1 -> {
                // Meshtastic Nodes
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(nodes, key = { it.nodeNum }) { node ->
                        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${node.longName} (${node.shortName})",
                                        fontWeight = FontWeight.Bold,
                                        color = p.textPrimary,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        buildString {
                                            append(node.nodeIdHex)
                                            node.batteryPct?.let { append(" • Batt $it%") }
                                            node.snrDb?.let { append(" • SNR ${"%.1f".format(it)}dB") }
                                            if (node.lastHeardSec > 0) append(" • ${formatRelativeTime(node.lastHeardSec)}")
                                        },
                                        fontSize = 11.sp,
                                        color = p.textSecondary
                                    )
                                }
                                OutlinedButton(
                                    onClick = { repository.sendTraceroute(node.nodeNum) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Trace", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                // Meshtastic MQTT Setup & Client Proxy
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("MQTT Proxy & Radio Config", fontWeight = FontWeight.Bold, color = p.textPrimary)
                                Text(mqttStatus, fontSize = 11.sp, color = if (mqttConnected) p.accent else p.textSecondary)
                            }
                            Switch(checked = mqttEnabled, onCheckedChange = { mqttEnabled = it })
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = mqttServer,
                            onValueChange = { mqttServer = it },
                            label = { Text("Broker Address") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = mqttUser,
                                onValueChange = { mqttUser = it },
                                label = { Text("Username") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = mqttPass,
                                onValueChange = { mqttPass = it },
                                label = { Text("Password") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = mqttRoot,
                            onValueChange = { mqttRoot = it },
                            label = { Text("Root Topic (e.g. msh/US)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Encryption Enabled", fontSize = 13.sp, color = p.textPrimary)
                            Switch(checked = mqttEncrypt, onCheckedChange = { mqttEncrypt = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Phone MQTT Client Proxy", fontSize = 13.sp, color = p.textPrimary)
                            Switch(checked = mqttProxy, onCheckedChange = { mqttProxy = it })
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                repository.applyMqttConfig(
                                    enabled = mqttEnabled,
                                    address = mqttServer.trim(),
                                    username = mqttUser.trim(),
                                    password = mqttPass,
                                    encryptionEnabled = mqttEncrypt,
                                    rootTopic = mqttRoot.trim(),
                                    proxyToClientEnabled = mqttProxy
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = p.secondary)
                        ) {
                            Text("Save & Connect MQTT")
                        }
                    }

                    if (mqttLog.isNotEmpty()) {
                        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                            Text("MQTT Proxy Traffic", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = p.accent)
                            Spacer(Modifier.height(4.dp))
                            mqttLog.take(10).forEach { line ->
                                Text(line, fontSize = 11.sp, color = p.textSecondary)
                            }
                        }
                    }
                }
            }

            3 -> {
                // Meshtastic Connection (BLE / TCP:4403 / Sim)
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (connState != ConnectionState.DISCONNECTED) {
                        OutlinedButton(onClick = { repository.disconnect() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Disconnect Meshtastic", color = p.danger)
                        }
                    }
                    WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Meshtastic BLE", fontWeight = FontWeight.Bold, color = p.textPrimary)
                            Button(
                                onClick = {
                                    if (isScanning) repository.bleScanner.stopScan()
                                    else {
                                        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                                        } else {
                                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                                        }
                                        blePermLauncher.launch(perms)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = p.secondary)
                            ) {
                                Text(if (isScanning) "Stop" else "Scan BLE")
                            }
                        }
                        bleDevices.forEach { d ->
                            TextButton(
                                onClick = {
                                    repository.connectBle(d.address)
                                    subTab = 0
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${d.name} • ${d.address} (${d.rssi} dBm)", color = p.textPrimary, fontSize = 12.sp)
                            }
                        }
                    }
                    WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Wi-Fi TCP (Port 4403)", fontWeight = FontWeight.Bold, color = p.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = tcpHost,
                                onValueChange = { tcpHost = it },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = {
                                repository.connectTcp(tcpHost.trim())
                                subTab = 0
                            }) { Text("Connect") }
                        }
                    }
                    Button(
                        onClick = {
                            repository.connectSimulated()
                            subTab = 0
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.secondary)
                    ) {
                        Text("Start Meshtastic Simulator")
                    }
                }
            }
        }
    }
}
