package com.waymark.meshcore.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.components.formatDistance
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsSheet(
    repository: WaymarkRepository,
    onDismiss: () -> Unit,
    onOpenSpectrum: () -> Unit
) {
    val p = LocalWaymarkPalette.current
    val context = LocalContext.current
    val contacts by repository.contacts.collectAsState()
    val messages by repository.messages.collectAsState()
    val selfInfo by repository.selfInfo.collectAsState()
    val phoneLoc by repository.phoneLocation.collectAsState()
    val prefs by repository.preferences.collectAsState()
    val traceResult by repository.lastTraceResult.collectAsState()
    val rangeTestActive by repository.rangeTestActive.collectAsState()
    val rangeTestSamples by repository.rangeTestSamples.collectAsState()
    val beaconActive by repository.beaconActive.collectAsState()

    var wardriveActive by remember { mutableStateOf(false) }
    var wardrivePings by remember { mutableIntStateOf(0) }
    var selectedTargetIdx by remember { mutableIntStateOf(0) }
    var showArmBeaconDialog by remember { mutableStateOf(false) }
    var beaconNote by remember { mutableStateOf("Check-In") }

    val locNodes = remember(contacts) { contacts.filter { it.hasValidLocation } }
    val myLat = phoneLoc?.first ?: selfInfo.advLat
    val myLon = phoneLoc?.second ?: selfInfo.advLon

    LaunchedEffect(wardriveActive) {
        while (wardriveActive) {
            repository.sendSelfAdvert(flood = true)
            wardrivePings++
            delay(15_000L)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = p.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Mesh Tools", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)

            // Quick Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { repository.sendSelfAdvert(flood = true) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                ) {
                    Icon(Icons.Default.Sensors, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Send Advert", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenSpectrum()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan & Traffic", fontSize = 12.sp, maxLines = 1)
                }
            }

            // Wardrive
            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wardrive Mode", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
                        Text(
                            if (wardriveActive) "Active • $wardrivePings adverts sent (15s)" else "Periodic adverts & node mapping on the move",
                            fontSize = 12.sp,
                            color = if (wardriveActive) p.accent else p.textSecondary
                        )
                    }
                    Switch(
                        checked = wardriveActive,
                        onCheckedChange = { wardriveActive = it }
                    )
                }
            }

            // Range Test Mode (Coverage Mapping)
            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Range Test Mode", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
                        val latest = rangeTestSamples.lastOrNull()
                        Text(
                            if (rangeTestActive) "Active • ${rangeTestSamples.size} pings" +
                                (latest?.let { " • ${it.rssiDbm} dBm / ${it.snrDb} dB" } ?: "")
                            else "Automated GPS-tagged ping sweep (${rangeTestSamples.size} saved)",
                            fontSize = 12.sp,
                            color = if (rangeTestActive) p.accent else p.textSecondary
                        )
                    }
                    Switch(
                        checked = rangeTestActive,
                        onCheckedChange = { active ->
                            if (active) repository.startRangeTest() else repository.stopRangeTest()
                        }
                    )
                }
                if (rangeTestSamples.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            val csv = repository.buildRangeTestCsv()
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_SUBJECT, "waymark_range_test.csv")
                                putExtra(Intent.EXTRA_TEXT, csv)
                            }
                            context.startActivity(Intent.createChooser(send, "Export Range Test CSV"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Export Range Test CSV", fontSize = 12.sp)
                    }
                }
            }

            // Emergency / Check-In Beacon
            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Emergency / Check-In Beacon", fontWeight = FontWeight.Bold, color = p.danger, fontSize = 14.sp)
                        Text(
                            if (beaconActive) "ACTIVE — Broadcasting GPS & battery every 2m"
                            else "Broadcasts GPS coordinates + battery on #Public",
                            fontSize = 12.sp,
                            color = if (beaconActive) p.danger else p.textSecondary
                        )
                    }
                    if (beaconActive) {
                        Button(
                            onClick = { repository.stopBeacon() },
                            colors = ButtonDefaults.buttonColors(containerColor = p.danger)
                        ) { Text("Stop", fontSize = 12.sp) }
                    } else {
                        OutlinedButton(onClick = { showArmBeaconDialog = true }) {
                            Text("Arm", fontSize = 12.sp, color = p.danger)
                        }
                    }
                }
            }

            // Line of Sight & Fresnel Zone
            WaymarkCard(modifier = Modifier.fillMaxWidth()) {
                Text("Line of Sight & Fresnel Zone", fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                if (locNodes.isNotEmpty() && (myLat != 0.0 || myLon != 0.0)) {
                    val target = locNodes[selectedTargetIdx.coerceIn(0, locNodes.lastIndex)]
                    val distM = MeshCoreProtocol.distanceMeters(myLat, myLon, target.latitude, target.longitude)
                    val fresnelM = MeshCoreProtocol.fresnelRadiusMeters(distM, selfInfo.radioFreqMhz)
                    val bearing = MeshCoreProtocol.bearingDegrees(myLat, myLon, target.latitude, target.longitude)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Target: ${target.name}", fontSize = 13.sp, color = p.accent, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { selectedTargetIdx = (selectedTargetIdx + 1) % locNodes.size }) {
                            Text("Next Node", fontSize = 12.sp)
                        }
                    }
                    Text(
                        "Distance: ${formatDistance(distM, prefs.useImperialUnits)} • Bearing: ${bearing.toInt()}°",
                        fontSize = 12.sp,
                        color = p.textPrimary
                    )
                    Text(
                        "60% 1st Fresnel Clearance: ${"%.1f".format(fresnelM * 0.6)} m (full ${"%.1f".format(fresnelM)} m) @ ${selfInfo.radioFreqMhz} MHz",
                        fontSize = 12.sp,
                        color = p.textSecondary
                    )
                } else {
                    Text("Connect GPS and have at least one node with coordinates to calculate Fresnel clearance.", fontSize = 12.sp, color = p.textSecondary)
                }
            }

            // Trace Path & Export CSV
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        contacts.firstOrNull()?.let { repository.tracePathTo(it) }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Trace Path", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        val csv = buildString {
                            appendLine("Name,Type,ShortID,Lat,Lon")
                            contacts.forEach { c ->
                                appendLine("\"${c.name}\",${c.nodeType.label},${c.shortId},${c.latitude},${c.longitude}")
                            }
                            appendLine()
                            appendLine("Conversation,Sender,Timestamp,Text")
                            messages.takeLast(500).forEach { m ->
                                appendLine("${m.conversationId},\"${m.senderName}\",${m.timestampSec},\"${m.text.replace("\"", "\"\"")}\"")
                            }
                        }
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT, "waymark_export.csv")
                            putExtra(Intent.EXTRA_TEXT, csv)
                        }
                        context.startActivity(Intent.createChooser(send, "Export CSV"))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Export CSV", fontSize = 12.sp)
                }
            }

            traceResult?.let { tr ->
                Text(
                    "Last Trace: ${if (tr.pathHashes.isEmpty()) "Direct" else tr.pathHashes.joinToString(" → ")} (${tr.finalSnrDb} dB)",
                    fontSize = 12.sp,
                    color = p.accent
                )
            }
        }
    }

    if (showArmBeaconDialog) {
        AlertDialog(
            onDismissRequest = { showArmBeaconDialog = false },
            title = { Text("Arm Check-In / SOS Beacon?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This broadcasts your GPS coordinates and battery every 2 minutes on #Public.")
                    OutlinedTextField(
                        value = beaconNote,
                        onValueChange = { beaconNote = it },
                        label = { Text("Beacon Label (e.g. SOS or Check-In)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        repository.startBeacon(0, 2, beaconNote.ifBlank { "Check-In" })
                        showArmBeaconDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.danger)
                ) { Text("Start Beacon") }
            },
            dismissButton = {
                TextButton(onClick = { showArmBeaconDialog = false }) { Text("Cancel") }
            }
        )
    }
}
