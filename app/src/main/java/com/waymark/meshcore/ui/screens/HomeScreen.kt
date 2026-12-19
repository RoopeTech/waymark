package com.waymark.meshcore.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.NodeType
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.components.ConnectionPill
import com.waymark.meshcore.ui.components.formatUptime
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    repository: WaymarkRepository,
    onOpenConnect: () -> Unit,
    onOpenChats: () -> Unit,
    onOpenNodes: () -> Unit,
    onOpenSpectrum: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val p = LocalWaymarkPalette.current
    val connState by repository.connectionState.collectAsState()
    val selfInfo by repository.selfInfo.collectAsState()
    val deviceInfo by repository.deviceInfo.collectAsState()
    val battery by repository.batteryInfo.collectAsState()
    val coreStats by repository.coreStats.collectAsState()
    val radioStats by repository.radioStats.collectAsState()
    val contacts by repository.contacts.collectAsState()
    val unreadCounts by repository.unreadCounts.collectAsState()
    val spectrum by repository.spectrumSamples.collectAsState()
    val prefs by repository.preferences.collectAsState()
    val phoneLoc by repository.phoneLocation.collectAsState()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val clockFmt = remember(prefs.use24HourClock) {
        SimpleDateFormat(if (prefs.use24HourClock) "HH:mm" else "h:mm a", Locale.getDefault())
    }
    val dateFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }

    val totalUnread = unreadCounts.values.sum()
    val grid = remember(selfInfo.advLat, selfInfo.advLon, phoneLoc) {
        val lat = if (selfInfo.advLat != 0.0) selfInfo.advLat else (phoneLoc?.first ?: 0.0)
        val lon = if (selfInfo.advLon != 0.0) selfInfo.advLon else (phoneLoc?.second ?: 0.0)
        MeshCoreProtocol.toMaidenhead(lat, lon)
    }
    val (sunrise, sunset) = remember(selfInfo.advLat, selfInfo.advLon, phoneLoc) {
        val lat = if (selfInfo.advLat != 0.0) selfInfo.advLat else (phoneLoc?.first ?: 0.0)
        val lon = if (selfInfo.advLon != 0.0) selfInfo.advLon else (phoneLoc?.second ?: 0.0)
        MeshCoreProtocol.sunriseSunsetStrings(lat, lon)
    }
    var showToolsSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Header: Waymark Title + Connection Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "MESHCORE",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp,
                    color = p.accent
                )
                Text(
                    text = if (connState == ConnectionState.CONNECTED) selfInfo.name else "Off-Grid LoRa Mesh",
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ConnectionPill(
                    state = connState,
                    label = when (connState) {
                        ConnectionState.CONNECTED -> deviceInfo.model.ifEmpty { "Connected" }
                        ConnectionState.SYNCING -> "Syncing..."
                        ConnectionState.CONNECTING -> "Connecting..."
                        ConnectionState.SCANNING -> "Scanning..."
                        ConnectionState.DISCONNECTED -> "Connect"
                    },
                    onClick = onOpenConnect
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = p.textSecondary)
                }
            }
        }

        // Hero Clock + Quick Advert Card
        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clockFmt.format(Date(nowMs)),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "${dateFmt.format(Date(nowMs))} • $grid • ↑$sunrise ↓$sunset",
                        fontSize = 11.sp,
                        color = p.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.End) {
                    Button(
                        onClick = { repository.sendSelfAdvert(flood = true) },
                        enabled = connState == ConnectionState.CONNECTED,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                    ) {
                        Icon(Icons.Default.Sensors, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Advert", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { showToolsSheet = true },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Tools", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Battery & Radio Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WaymarkCard(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BatteryFull, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Battery", fontSize = 12.sp, color = p.textSecondary, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (battery.millivolts > 0) "${battery.percentage}%" else "—",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.textPrimary,
                    maxLines = 1
                )
                Text(
                    text = if (battery.millivolts > 0) "${battery.millivolts}mV • ${formatUptime(coreStats.uptimeSec)}" else "No telemetry",
                    fontSize = 11.sp,
                    color = p.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            WaymarkCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenSpectrum
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CellTower, contentDescription = null, tint = p.secondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("LoRa Radio", fontSize = 12.sp, color = p.textSecondary, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "%.3f MHz".format(selfInfo.radioFreqMhz),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "SF${selfInfo.radioSf} • ${selfInfo.radioBwKhz.toInt()}k • ${selfInfo.txPower}dBm",
                    fontSize = 11.sp,
                    color = p.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Mini Spectrum & Noise Floor Card
        WaymarkCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenSpectrum
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Spectrum",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "Floor ${radioStats.noiseFloorDbm} dBm • SNR ${"%.1f".format(radioStats.lastSnrDb)} dB",
                    fontSize = 11.sp,
                    color = p.accent,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(Modifier.height(10.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                val samples = spectrum.takeLast(60)
                if (samples.size >= 2) {
                    val path = Path()
                    val minDbm = -130f
                    val maxDbm = -50f
                    samples.forEachIndexed { idx, s ->
                        val x = (idx.toFloat() / (samples.size - 1)) * size.width
                        val norm = ((s.rssiDbm - minDbm) / (maxDbm - minDbm)).coerceIn(0f, 1f)
                        val y = size.height * (1f - norm)
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = p.accent, style = Stroke(width = 3f))
                } else {
                    drawLine(
                        color = p.border,
                        start = Offset(0f, size.height * 0.7f),
                        end = Offset(size.width, size.height * 0.7f),
                        strokeWidth = 2f
                    )
                }
            }
        }

        // Chats & Nodes Quick Cards
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WaymarkCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenChats
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, tint = p.accent)
                    if (totalUnread > 0) {
                        Badge(containerColor = p.accent, contentColor = p.bg) {
                            Text("$totalUnread")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Chats", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Text(
                    if (totalUnread > 0) "$totalUnread unread" else "All caught up",
                    fontSize = 12.sp,
                    color = p.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            WaymarkCard(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onOpenNodes
            ) {
                val rptCount = contacts.count { it.nodeType == NodeType.REPEATER }
                Icon(Icons.Default.Hub, contentDescription = null, tint = p.secondary)
                Spacer(Modifier.height(8.dp))
                Text("Nodes", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Text(
                    "${contacts.size} • $rptCount rpt",
                    fontSize = 12.sp,
                    color = p.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // GPS & Map Quick Card
        WaymarkCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenMap
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("GPS & Mesh Map", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.textPrimary, maxLines = 1)
                    val lat = phoneLoc?.first ?: selfInfo.advLat
                    val lon = phoneLoc?.second ?: selfInfo.advLon
                    Text(
                        if (lat != 0.0 || lon != 0.0) "%.4f, %.4f (%s)".format(lat, lon, grid)
                        else "Tap to open map & compass HUD",
                        fontSize = 12.sp,
                        color = p.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(
                    onClick = { repository.syncPhoneGpsToRadio() },
                    enabled = connState == ConnectionState.CONNECTED && phoneLoc != null,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Sync GPS", fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }

    if (showToolsSheet) {
        ToolsSheet(
            repository = repository,
            onDismiss = { showToolsSheet = false },
            onOpenSpectrum = onOpenSpectrum
        )
    }
}
