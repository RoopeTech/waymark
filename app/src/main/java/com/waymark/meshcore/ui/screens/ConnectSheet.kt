package com.waymark.meshcore.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.transport.UsbSerialTransport
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectSheet(
    repository: WaymarkRepository,
    onDismiss: () -> Unit
) {
    val p = LocalWaymarkPalette.current
    val context = LocalContext.current
    val connState by repository.connectionState.collectAsState()
    val statusBanner by repository.statusBanner.collectAsState()
    val bleDevices by repository.bleScanner.devices.collectAsState()
    val isScanning by repository.bleScanner.isScanning.collectAsState()
    val prefs by repository.preferences.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var tcpHost by remember { mutableStateOf(prefs.lastTcpHost) }
    var tcpPort by remember { mutableStateOf(prefs.lastTcpPort.toString()) }
    var usbDevices by remember { mutableStateOf(UsbSerialTransport.listDevices(context)) }

    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            repository.bleScanner.startScan()
        }
    }

    fun requestBleAndScan() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        blePermLauncher.launch(perms)
    }

    DisposableEffect(Unit) {
        onDispose { repository.bleScanner.stopScan() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        contentColor = p.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Connect Radio",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.textPrimary
                    )
                    Text(
                        text = statusBanner ?: connState.name,
                        fontSize = 12.sp,
                        color = p.textSecondary
                    )
                }
                if (connState != ConnectionState.DISCONNECTED) {
                    OutlinedButton(onClick = { repository.disconnect() }) {
                        Text("Disconnect", color = p.danger)
                    }
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = p.surface,
                contentColor = p.accent
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("BLE") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Wi-Fi TCP") })
                Tab(selected = selectedTab == 2, onClick = {
                    selectedTab = 2
                    usbDevices = UsbSerialTransport.listDevices(context)
                }, text = { Text("USB") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Sim") })
            }

            when (selectedTab) {
                0 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isScanning) "Scanning for Waymark / MeshCore..." else "Bluetooth Low Energy",
                            color = p.textSecondary,
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = {
                                if (isScanning) repository.bleScanner.stopScan()
                                else requestBleAndScan()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                        ) {
                            Icon(
                                if (isScanning) Icons.Default.Stop else Icons.Default.BluetoothSearching,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isScanning) "Stop" else "Scan")
                        }
                    }

                    if (prefs.lastBleAddress != null) {
                        WaymarkCard(
                            onClick = {
                                repository.connectBle(prefs.lastBleAddress!!, prefs.lastBleName)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Last Connected", fontSize = 11.sp, color = p.accent, fontWeight = FontWeight.Bold)
                                    Text(prefs.lastBleName ?: prefs.lastBleAddress!!, color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                                    Text(prefs.lastBleAddress!!, fontSize = 11.sp, color = p.textSecondary)
                                }
                                Icon(Icons.Default.BluetoothConnected, contentDescription = null, tint = p.accent)
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(bleDevices, key = { it.address }) { dev ->
                            WaymarkCard(
                                onClick = {
                                    repository.connectBle(dev.address, dev.name)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(dev.name, color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                                        Text(dev.address, fontSize = 11.sp, color = p.textSecondary)
                                    }
                                    Text("${dev.rssi} dBm", fontSize = 12.sp, color = p.accent)
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Text(
                        "Connect to Waymark / MeshCore Wi-Fi companion over TCP (default port 5000).",
                        color = p.textSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = tcpHost,
                        onValueChange = { tcpHost = it },
                        label = { Text("Device IP / Hostname") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tcpPort,
                        onValueChange = { tcpPort = it.filter { c -> c.isDigit() } },
                        label = { Text("TCP Port") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val port = tcpPort.toIntOrNull() ?: 5000
                            repository.connectTcp(tcpHost.trim(), port)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                    ) {
                        Icon(Icons.Default.Wifi, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Connect Wi-Fi TCP")
                    }
                }

                2 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("USB OTG Serial (-usb builds)", color = p.textSecondary, fontSize = 13.sp)
                        TextButton(onClick = { usbDevices = UsbSerialTransport.listDevices(context) }) {
                            Text("Refresh", color = p.accent)
                        }
                    }
                    if (usbDevices.isEmpty()) {
                        Text(
                            "No USB serial devices detected. Connect your MeshCore/Waymark USB radio via OTG cable.",
                            color = p.textSecondary,
                            fontSize = 13.sp
                        )
                    } else {
                        usbDevices.forEach { dev ->
                            WaymarkCard(
                                onClick = {
                                    repository.connectUsb(dev.address.toIntOrNull())
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(dev.name, color = p.textPrimary, fontWeight = FontWeight.SemiBold)
                                        Text("USB Device #${dev.address}", fontSize = 11.sp, color = p.textSecondary)
                                    }
                                    Icon(Icons.Default.Usb, contentDescription = null, tint = p.accent)
                                }
                            }
                        }
                    }
                }

                3 -> {
                    Text(
                        "Launch an interactive simulated MeshCore node (Wio Tracker L2 Pro) with live spectrum, sample repeaters, telemetry, and chats.",
                        color = p.textSecondary,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = {
                            repository.connectSimulated()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Start MeshCore Simulator")
                    }
                }
            }
        }
    }
}
