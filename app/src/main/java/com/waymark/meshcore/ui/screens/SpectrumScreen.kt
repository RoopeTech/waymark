package com.waymark.meshcore.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.model.TrafficPacket
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpectrumScreen(repository: WaymarkRepository) {
    val p = LocalWaymarkPalette.current
    val radioStats by repository.radioStats.collectAsState()
    val packetStats by repository.packetStats.collectAsState()
    val samples by repository.spectrumSamples.collectAsState()
    val packets by repository.trafficPackets.collectAsState()
    val selfInfo by repository.selfInfo.collectAsState()
    val connState by repository.connectionState.collectAsState()

    var tab by remember { mutableIntStateOf(0) }
    var chartStyle by remember { mutableStateOf("Modern") }
    var tappedSampleIdx by remember { mutableStateOf<Int?>(null) }
    var selectedPacket by remember { mutableStateOf<TrafficPacket?>(null) }

    val peakRssi = remember(samples) { samples.maxOfOrNull { it.rssiDbm } ?: radioStats.lastRssiDbm }
    val marginDb = radioStats.lastRssiDbm - radioStats.noiseFloorDbm

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Spectrum & Traffic", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Text(
                    "%.3f MHz • SF%d • BW %.1f kHz".format(selfInfo.radioFreqMhz, selfInfo.radioSf, selfInfo.radioBwKhz),
                    fontSize = 12.sp,
                    color = p.textSecondary
                )
            }
            Button(
                onClick = { repository.sendSelfAdvert(flood = true) },
                enabled = connState == com.waymark.meshcore.model.ConnectionState.CONNECTED,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent)
            ) {
                Icon(Icons.Default.Sensors, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Advert", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
        Spacer(Modifier.height(10.dp))

        TabRow(selectedTabIndex = tab, containerColor = p.surface, contentColor = p.accent) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Spectrum", maxLines = 1, softWrap = false) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Traffic (${packets.size})", maxLines = 1, softWrap = false) })
        }
        Spacer(Modifier.height(12.dp))

        if (tab == 0) {
            // Now / Floor / Peak / Margin Meters (2x2 grid so labels & values never wrap)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricBox("NOW", "${radioStats.lastRssiDbm} dBm", p.accent, Modifier.weight(1f))
                    MetricBox("FLOOR", "${radioStats.noiseFloorDbm} dBm", p.textPrimary, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricBox("PEAK", "$peakRssi dBm", p.warning, Modifier.weight(1f))
                    MetricBox("MARGIN", "+$marginDb dB", p.secondary, Modifier.weight(1f))
                }
            }

            Spacer(Modifier.height(10.dp))

            // 5 Chart Styles (WaymarkOS parity)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Modern", "Radio Screen", "Analyzer", "Waterfall", "Line Chart").forEach { style ->
                    FilterChip(
                        selected = chartStyle == style,
                        onClick = { chartStyle = style },
                        label = { Text(style, fontSize = 11.sp) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Live Signal Trace (tap any point for readout)
            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                val list = samples.takeLast(100)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$chartStyle • Live RSSI & Floor", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                    tappedSampleIdx?.let { idx ->
                        list.getOrNull(idx)?.let { s ->
                            val ageSec = ((System.currentTimeMillis() - s.timestampMs) / 1000L).coerceAtLeast(0)
                            Text(
                                "${s.rssiDbm} dBm (+${s.rssiDbm - s.noiseFloorDbm}dB) • ${ageSec}s ago",
                                fontSize = 11.sp,
                                color = p.accent
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .pointerInput(list.size) {
                            detectTapGestures { offset ->
                                if (list.isNotEmpty()) {
                                    val idx = ((offset.x / size.width) * (list.size - 1)).toInt()
                                        .coerceIn(0, list.lastIndex)
                                    tappedSampleIdx = idx
                                }
                            }
                        }
                ) {
                    val minDbm = -130f
                    val maxDbm = -40f
                    for (dbm in listOf(-120, -100, -80, -60)) {
                        val y = size.height * (1f - ((dbm - minDbm) / (maxDbm - minDbm)))
                        drawLine(p.border, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    if (list.size >= 2) {
                        when (chartStyle) {
                            "Analyzer" -> {
                                val barW = (size.width / list.size).coerceAtLeast(2f)
                                list.forEachIndexed { idx, s ->
                                    val norm = ((s.rssiDbm - minDbm) / (maxDbm - minDbm)).coerceIn(0f, 1f)
                                    val topY = size.height * (1f - norm)
                                    drawRect(
                                        color = p.accent.copy(alpha = 0.85f),
                                        topLeft = Offset(idx * barW, topY),
                                        size = Size((barW - 1f).coerceAtLeast(1f), size.height - topY)
                                    )
                                }
                            }
                            "Waterfall" -> {
                                val barW = size.width / list.size
                                list.forEachIndexed { i, s ->
                                    val level = ((s.rssiDbm + 125f) / 65f).coerceIn(0f, 1f)
                                    val c = when {
                                        level > 0.7f -> p.danger
                                        level > 0.4f -> p.warning
                                        else -> p.accent
                                    }
                                    drawRect(
                                        color = c.copy(alpha = 0.25f + level * 0.75f),
                                        topLeft = Offset(i * barW, 0f),
                                        size = Size(barW + 1f, size.height)
                                    )
                                }
                            }
                            else -> {
                                val rssiPath = Path()
                                val floorPath = Path()
                                list.forEachIndexed { idx, s ->
                                    val x = (idx.toFloat() / (list.size - 1)) * size.width
                                    val yr = size.height * (1f - ((s.rssiDbm - minDbm) / (maxDbm - minDbm)).coerceIn(0f, 1f))
                                    val yf = size.height * (1f - ((s.noiseFloorDbm - minDbm) / (maxDbm - minDbm)).coerceIn(0f, 1f))
                                    if (idx == 0) {
                                        rssiPath.moveTo(x, yr)
                                        floorPath.moveTo(x, yf)
                                    } else {
                                        rssiPath.lineTo(x, yr)
                                        floorPath.lineTo(x, yf)
                                    }
                                }
                                drawPath(floorPath, color = p.textSecondary.copy(alpha = 0.6f), style = Stroke(width = 2f))
                                drawPath(
                                    rssiPath,
                                    color = if (chartStyle == "Radio Screen") p.warning else p.accent,
                                    style = Stroke(width = 4f)
                                )
                            }
                        }
                        tappedSampleIdx?.let { idx ->
                            if (idx in list.indices) {
                                val x = (idx.toFloat() / (list.size - 1)) * size.width
                                drawLine(p.warning, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Waterfall Heat Strip
            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Text("Channel Activity Heat Strip", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                Spacer(Modifier.height(8.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    val list = samples.takeLast(80)
                    if (list.isNotEmpty()) {
                        val barW = size.width / list.size
                        list.forEachIndexed { i, s ->
                            val level = ((s.rssiDbm + 125f) / 65f).coerceIn(0f, 1f)
                            val c = when {
                                level > 0.7f -> p.danger
                                level > 0.4f -> p.warning
                                else -> p.accent
                            }
                            drawRect(
                                color = c.copy(alpha = 0.25f + level * 0.75f),
                                topLeft = Offset(i * barW, 0f),
                                size = Size(barW + 1f, size.height)
                            )
                        }
                    } else {
                        drawRect(
                            brush = Brush.horizontalGradient(listOf(p.surfaceElevated, p.surface)),
                            size = size
                        )
                    }
                }
            }
        } else {
            // Packet Stats Strip
            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("RX: ${packetStats.packetsRecv}", fontSize = 12.sp, color = p.accent, fontWeight = FontWeight.Bold)
                    Text("TX: ${packetStats.packetsSent}", fontSize = 12.sp, color = p.secondary, fontWeight = FontWeight.Bold)
                    Text("Err: ${packetStats.recvErrors}", fontSize = 12.sp, color = p.danger, fontWeight = FontWeight.Bold)
                    Text("Air TX: ${radioStats.txAirTimeSec}s", fontSize = 12.sp, color = p.textSecondary)
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(packets, key = { it.id }) { pkt ->
                    WaymarkCard(
                        onClick = { selectedPacket = pkt },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Type 0x%02X • Route %d • %d bytes".format(pkt.payloadType, pkt.routeType, pkt.sizeBytes),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.textPrimary
                                )
                                Text(
                                    text = pkt.rawHex.take(28),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = p.textSecondary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${pkt.rssiDbm} dBm", fontSize = 12.sp, color = p.accent, fontWeight = FontWeight.Bold)
                                Text("SNR ${"%.1f".format(pkt.snrDb)} dB", fontSize = 11.sp, color = p.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedPacket?.let { pkt ->
        ModalBottomSheet(
            onDismissRequest = { selectedPacket = null },
            containerColor = p.bg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Packet Details", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                val audience = when (pkt.payloadType) {
                    2, 6 -> "Direct / Text (you or other nodes)"
                    5 -> "Group Channel (check your channel list)"
                    4 -> "Node Advertisement"
                    else -> "Mesh Infrastructure / Other nodes"
                }
                Text("Audience: $audience", fontSize = 13.sp, color = p.secondary, fontWeight = FontWeight.SemiBold)
                Text("RSSI: ${pkt.rssiDbm} dBm  •  SNR: ${pkt.snrDb} dB", color = p.accent)
                Text("Payload Type: ${pkt.payloadType}  •  Route Type: ${pkt.routeType}  •  Size: ${pkt.sizeBytes} B", color = p.textSecondary)
                if (pkt.pathHex.isNotEmpty()) {
                    Text("Path Hex: ${pkt.pathHex.uppercase()}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = p.textPrimary)
                }
                Surface(shape = RoundedCornerShape(8.dp), color = p.surface, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = pkt.rawHex.uppercase(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = p.textSecondary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun MetricBox(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    val p = LocalWaymarkPalette.current
    WaymarkCard(modifier = modifier) {
        Text(label, fontSize = 10.sp, color = p.textSecondary, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 15.sp, color = valueColor, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}
