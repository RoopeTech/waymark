package com.waymark.meshcore.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.waymark.meshcore.BuildConfig
import com.waymark.meshcore.data.WaymarkRepository
import com.waymark.meshcore.model.WaymarkThemeMode
import com.waymark.meshcore.protocol.RadioPresets
import com.waymark.meshcore.ui.components.WaymarkCard
import com.waymark.meshcore.ui.theme.LocalWaymarkPalette
import com.waymark.meshcore.update.AppUpdater
import com.waymark.meshcore.update.ReleaseInfo
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: WaymarkRepository,
    onOpenConnect: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val p = LocalWaymarkPalette.current
    val selfInfo by repository.selfInfo.collectAsState()
    val deviceInfo by repository.deviceInfo.collectAsState()
    val prefs by repository.preferences.collectAsState()
    val exportedKey by repository.exportedPrivateKeyHex.collectAsState()
    val clockDrift by repository.clockDriftSec.collectAsState()

    var nodeName by remember(selfInfo.name) { mutableStateOf(selfInfo.name) }
    var txPower by remember(selfInfo.txPower) { mutableStateOf(selfInfo.txPower.toString()) }
    var customFreq by remember(selfInfo.radioFreqMhz) { mutableStateOf(selfInfo.radioFreqMhz.toString()) }
    var customBw by remember(selfInfo.radioBwKhz) { mutableStateOf(selfInfo.radioBwKhz.toString()) }
    var customSf by remember(selfInfo.radioSf) { mutableStateOf(selfInfo.radioSf.toString()) }
    var customCr by remember(selfInfo.radioCr) { mutableStateOf(selfInfo.radioCr.toString()) }
    var pathHashMode by remember(deviceInfo.pathHashMode) { mutableIntStateOf(deviceInfo.pathHashMode) }

    var showPresets by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showImportKeyDialog by remember { mutableStateOf(false) }
    var updateRepo by remember(prefs.updateRepo) { mutableStateOf(prefs.updateRepo) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var latestRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var downloadProgress by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    Scaffold(
        containerColor = p.bg,
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    title = { Text("Settings", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = p.surface, titleContentColor = p.textPrimary)
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

        // 1. LoRa Radio & Presets
        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
            Text("LoRa Radio", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.accent)
            Spacer(Modifier.height(8.dp))
            val currentPreset = RadioPresets.findMatching(
                selfInfo.radioFreqMhz, selfInfo.radioBwKhz, selfInfo.radioSf, selfInfo.radioCr
            )
            OutlinedButton(
                onClick = { showPresets = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(currentPreset?.name ?: "Choose Regional Preset (28+)")
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customFreq,
                    onValueChange = { customFreq = it },
                    label = { Text("Freq (MHz)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = customBw,
                    onValueChange = { customBw = it },
                    label = { Text("BW (kHz)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customSf,
                    onValueChange = { customSf = it },
                    label = { Text("SF (5-12)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = customCr,
                    onValueChange = { customCr = it },
                    label = { Text("CR (5-8)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = txPower,
                    onValueChange = { txPower = it },
                    label = { Text("TX dBm") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
            Spacer(Modifier.height(8.dp))
            Text("Path Hash Size", fontSize = 12.sp, color = p.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "1 byte", 1 to "2 bytes", 2 to "3 bytes").forEach { (mode, label) ->
                    FilterChip(
                        selected = pathHashMode == mode,
                        onClick = { pathHashMode = mode },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    repository.setCustomRadio(
                        freqMhz = customFreq.toDoubleOrNull() ?: selfInfo.radioFreqMhz,
                        bwKhz = customBw.toDoubleOrNull() ?: selfInfo.radioBwKhz,
                        sf = customSf.toIntOrNull() ?: selfInfo.radioSf,
                        cr = customCr.toIntOrNull() ?: selfInfo.radioCr,
                        txPowerDbm = txPower.toIntOrNull() ?: selfInfo.txPower,
                        pathHashMode = pathHashMode
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent)
            ) {
                Text("Save Radio Settings")
            }
        }

        // 2. Identity & Profile
        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
            Text("Identity & Node", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.secondary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = nodeName,
                    onValueChange = { nodeName = it },
                    label = { Text("Advert Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { repository.setNodeName(nodeName.trim()) }) {
                    Text("Save")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { repository.exportPrivateKey() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Export Key", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { showImportKeyDialog = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Import Key", fontSize = 12.sp)
                }
            }
            exportedKey?.let { key ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Key: $key",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = p.warning
                )
            }
        }

        // 3. Appearance & Units
        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
            Text("Appearance & Units", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
            Spacer(Modifier.height(8.dp))
            Text("Theme", fontSize = 12.sp, color = p.textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WaymarkThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.themeMode == mode,
                        onClick = { repository.updatePrefs { it.copy(themeMode = mode) } },
                        label = { Text(mode.label, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Imperial Units (ft / mi)", color = p.textPrimary, fontSize = 14.sp)
                Switch(
                    checked = prefs.useImperialUnits,
                    onCheckedChange = { v -> repository.updatePrefs { it.copy(useImperialUnits = v) } }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("24-Hour Clock", color = p.textPrimary, fontSize = 14.sp)
                Switch(
                    checked = prefs.use24HourClock,
                    onCheckedChange = { v -> repository.updatePrefs { it.copy(use24HourClock = v) } }
                )
            }
        }

        // 4. Network & Connections
        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
            Text("Network & Transport", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onOpenConnect,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Manage BLE / Wi-Fi TCP / USB Connection")
            }
        }

        // 5. System & Security
        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
            Text("System", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text("Model: ${deviceInfo.model.ifEmpty { "—" }}", fontSize = 12.sp, color = p.textSecondary)
            Text("Firmware: ${deviceInfo.version.ifEmpty { "—" }} (${deviceInfo.fwBuild})", fontSize = 12.sp, color = p.textSecondary)
            Text("BLE PIN: ${deviceInfo.blePin}", fontSize = 12.sp, color = p.textSecondary)
            Text(
                text = "Clock Drift: ${clockDrift?.let { "${it}s" } ?: "Synced"} (${java.util.TimeZone.getDefault().id})",
                fontSize = 12.sp,
                color = p.textSecondary
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { repository.syncClockNow() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Sync Clock Now", fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showPinDialog = true }, modifier = Modifier.weight(1f)) {
                    Text("Set BLE PIN", fontSize = 12.sp)
                }
                OutlinedButton(onClick = { repository.rebootDevice() }, modifier = Modifier.weight(1f)) {
                    Text("Reboot", fontSize = 12.sp, color = p.warning)
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = { showResetConfirm = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Factory Reset Radio", color = p.danger)
            }
        }

        // 6. App Updates (GitHub Releases)
        WaymarkCard(modifier = Modifier.fillMaxWidth()) {
            Text("App Updates (GitHub)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.accent)
            Text("Installed: v${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = p.textSecondary)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = updateRepo,
                onValueChange = {
                    updateRepo = it
                    repository.updatePrefs { prefsCur -> prefsCur.copy(updateRepo = it.trim()) }
                },
                label = { Text("GitHub Repo (owner/repo)") },
                placeholder = { Text("e.g. yourname/waymark") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    updateStatus = "Checking GitHub..."
                    latestRelease = null
                    scope.launch {
                        val res = AppUpdater.checkLatestRelease(updateRepo)
                        res.onSuccess { rel ->
                            latestRelease = rel
                            updateStatus = "Latest: ${rel.tagName} (${rel.apkName})"
                        }.onFailure { err ->
                            updateStatus = "Check failed: ${err.message}"
                        }
                    }
                },
                enabled = updateRepo.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Check for App Update")
            }
            updateStatus?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(msg, fontSize = 12.sp, color = p.textPrimary)
            }
            latestRelease?.let { rel ->
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        downloadProgress = 0
                        scope.launch {
                            val res = AppUpdater.downloadAndInstall(context, rel.apkUrl) { pct ->
                                downloadProgress = pct
                            }
                            downloadProgress = null
                            res.onFailure { err ->
                                updateStatus = "Install failed: ${err.message}"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                ) {
                    Text(
                        if (downloadProgress != null) "Downloading ${downloadProgress}%..."
                        else "Download & Install ${rel.tagName}"
                    )
                }
            }
        }
    }
    }

    if (showPresets) {
        AlertDialog(
            onDismissRequest = { showPresets = false },
            title = { Text("Select LoRa Preset") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(RadioPresets.all) { preset ->
                        TextButton(
                            onClick = {
                                repository.applyRadioPreset(preset, txPower.toIntOrNull() ?: 22)
                                showPresets = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(preset.name, fontWeight = FontWeight.Bold, color = p.textPrimary)
                                Text(
                                    "${preset.region} • ${preset.freqMhz} MHz • SF${preset.sf} BW ${preset.bwKhz}",
                                    fontSize = 11.sp,
                                    color = p.textSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPresets = false }) { Text("Close") }
            }
        )
    }

    if (showPinDialog) {
        var pinText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Set BLE Pairing PIN") },
            text = {
                OutlinedTextField(
                    value = pinText,
                    onValueChange = { pinText = it.filter { c -> c.isDigit() }.take(6) },
                    label = { Text("6-digit PIN") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    pinText.toIntOrNull()?.let { repository.setDevicePin(it) }
                    showPinDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Factory Reset Radio?") },
            text = { Text("This erases the node's identity key, contacts, and channels on the hardware.") },
            confirmButton = {
                Button(
                    onClick = {
                        repository.factoryResetDevice()
                        showResetConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.danger)
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showImportKeyDialog) {
        var keyHex by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportKeyDialog = false },
            title = { Text("Import Private Key") },
            text = {
                OutlinedTextField(
                    value = keyHex,
                    onValueChange = { keyHex = it },
                    label = { Text("64-byte Hex Private Key") },
                    maxLines = 3
                )
            },
            confirmButton = {
                Button(onClick = {
                    repository.importPrivateKey(keyHex)
                    showImportKeyDialog = false
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportKeyDialog = false }) { Text("Cancel") }
            }
        )
    }
}
