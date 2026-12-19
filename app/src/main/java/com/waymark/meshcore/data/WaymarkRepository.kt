package com.waymark.meshcore.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import androidx.core.app.ActivityCompat
import com.waymark.meshcore.auto.CarNotificationHelper
import com.waymark.meshcore.model.*
import com.waymark.meshcore.protocol.*
import com.waymark.meshcore.service.WaymarkMeshService
import com.waymark.meshcore.transport.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom
import java.util.UUID

class WaymarkRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storage = WaymarkStorage(context)

    private var transport: MeshTransport? = null
    private var incomingJob: Job? = null
    private var pollJob: Job? = null
    private var stateJob: Job? = null

    private val cmdMutex = Mutex()
    private var pendingReply: CompletableDeferred<ByteArray>? = null
    private var expectedResponseCodes: Set<Int> = emptySet()

    val bleScanner = BleScanner(context)

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState = _connectionState.asStateFlow()

    private val _activeTransportType = MutableStateFlow<TransportType?>(null)
    val activeTransportType = _activeTransportType.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>("Not connected")
    val statusBanner = _statusBanner.asStateFlow()

    private val _selfInfo = MutableStateFlow(SelfInfo())
    val selfInfo = _selfInfo.asStateFlow()

    private val _deviceInfo = MutableStateFlow(DeviceInfo())
    val deviceInfo = _deviceInfo.asStateFlow()

    private val _batteryInfo = MutableStateFlow(BatteryInfo())
    val batteryInfo = _batteryInfo.asStateFlow()

    private val _coreStats = MutableStateFlow(CoreStats())
    val coreStats = _coreStats.asStateFlow()

    private val _radioStats = MutableStateFlow(RadioStats())
    val radioStats = _radioStats.asStateFlow()

    private val _packetStats = MutableStateFlow(PacketStats())
    val packetStats = _packetStats.asStateFlow()

    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts = _contacts.asStateFlow()

    private val _channels = MutableStateFlow<List<Channel>>(emptyList())
    val channels = _channels.asStateFlow()

    private val _messages = MutableStateFlow<List<MeshMessage>>(emptyList())
    val messages = _messages.asStateFlow()

    private val _unreadCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val unreadCounts = _unreadCounts.asStateFlow()

    private val _mutedConversations = MutableStateFlow<Set<String>>(emptySet())
    val mutedConversations = _mutedConversations.asStateFlow()

    private val _blockedKeys = MutableStateFlow<Set<String>>(emptySet())
    val blockedKeys = _blockedKeys.asStateFlow()

    private val _spectrumSamples = MutableStateFlow<List<SpectrumSample>>(emptyList())
    val spectrumSamples = _spectrumSamples.asStateFlow()

    private val _trafficPackets = MutableStateFlow<List<TrafficPacket>>(emptyList())
    val trafficPackets = _trafficPackets.asStateFlow()

    private val _repeaterStatuses = MutableStateFlow<Map<String, RepeaterStatus>>(emptyMap())
    val repeaterStatuses = _repeaterStatuses.asStateFlow()

    private val _telemetryByNode = MutableStateFlow<Map<String, List<TelemetryReading>>>(emptyMap())
    val telemetryByNode = _telemetryByNode.asStateFlow()

    private val _repeaterLoginState = MutableStateFlow<Map<String, String>>(emptyMap())
    val repeaterLoginState = _repeaterLoginState.asStateFlow()

    private val _cliOutputs = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val cliOutputs = _cliOutputs.asStateFlow()

    private val _lastTraceResult = MutableStateFlow<TraceResult?>(null)
    val lastTraceResult = _lastTraceResult.asStateFlow()

    private val _preferences = MutableStateFlow(AppPreferences())
    val preferences = _preferences.asStateFlow()

    private val _phoneLocation = MutableStateFlow<Pair<Double, Double>?>(null)
    val phoneLocation = _phoneLocation.asStateFlow()

    private val _exportedPrivateKeyHex = MutableStateFlow<String?>(null)
    val exportedPrivateKeyHex = _exportedPrivateKeyHex.asStateFlow()

    private val _clockDriftSec = MutableStateFlow<Long?>(null)
    val clockDriftSec = _clockDriftSec.asStateFlow()

    private val _isRecordingTrip = MutableStateFlow(false)
    val isRecordingTrip = _isRecordingTrip.asStateFlow()

    private val _activeTripPoints = MutableStateFlow<List<TripPoint>>(emptyList())
    val activeTripPoints = _activeTripPoints.asStateFlow()

    private val _trips = MutableStateFlow<List<TripRecord>>(emptyList())
    val trips = _trips.asStateFlow()

    private val _rangeTestActive = MutableStateFlow(false)
    val rangeTestActive = _rangeTestActive.asStateFlow()

    private val _rangeTestSamples = MutableStateFlow<List<RangeTestSample>>(emptyList())
    val rangeTestSamples = _rangeTestSamples.asStateFlow()

    private val _beaconActive = MutableStateFlow(false)
    val beaconActive = _beaconActive.asStateFlow()

    private var activeTripStartMs: Long = 0L
    private var rangeTestJob: Job? = null
    private var beaconJob: Job? = null

    private var activeConversationId: String? = null
    private var locationListener: LocationListener? = null
    private var manualDisconnect = false
    private var reconnectJob: Job? = null

    init {
        val persisted = storage.load()
        _messages.value = persisted.messages
        _contacts.value = persisted.contacts
        _channels.value = persisted.channels.ifEmpty {
            listOf(Channel(0, "Public", Channel.PUBLIC_CHANNEL_SECRET_HEX))
        }
        _blockedKeys.value = persisted.blockedKeys
        _mutedConversations.value = persisted.mutedConversations
        _unreadCounts.value = persisted.unreadCounts
        _trips.value = persisted.trips
        _preferences.value = persisted.preferences
    }

    private fun persistNow() {
        scope.launch {
            storage.save(
                PersistedState(
                    messages = _messages.value.takeLast(1500),
                    contacts = _contacts.value,
                    channels = _channels.value,
                    blockedKeys = _blockedKeys.value,
                    mutedConversations = _mutedConversations.value,
                    unreadCounts = _unreadCounts.value,
                    trips = _trips.value,
                    preferences = _preferences.value
                )
            )
        }
    }

    // --- Connection Management ---

    fun connectBle(address: String, name: String? = null) {
        manualDisconnect = false
        reconnectJob?.cancel()
        bleScanner.stopScan()
        updatePrefs {
            it.copy(
                lastTransportType = TransportType.BLE,
                lastBleAddress = address,
                lastBleName = name ?: it.lastBleName
            )
        }
        startTransport(BleTransport(context, address))
    }

    fun connectTcp(host: String, port: Int = 5000) {
        manualDisconnect = false
        reconnectJob?.cancel()
        val hosts = host.split(",", ";", " ")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("192.168.4.1") }
        updatePrefs {
            it.copy(
                lastTransportType = TransportType.WIFI_TCP,
                lastTcpHost = hosts.first(),
                lastTcpPort = port,
                tcpHosts = hosts
            )
        }
        scope.launch {
            for (h in hosts) {
                _statusBanner.value = "Trying Wi-Fi $h:$port..."
                val t = TcpTransport(h, port)
                if (t.connect()) {
                    t.disconnect()
                    startTransport(TcpTransport(h, port))
                    return@launch
                }
            }
            _statusBanner.value = "Could not reach any Wi-Fi address"
        }
    }

    fun connectUsb(deviceId: Int? = null) {
        manualDisconnect = false
        reconnectJob?.cancel()
        updatePrefs { it.copy(lastTransportType = TransportType.USB_SERIAL) }
        startTransport(UsbSerialTransport(context, deviceId))
    }

    fun connectSimulated() {
        manualDisconnect = false
        reconnectJob?.cancel()
        startTransport(SimulatedTransport())
    }

    fun disconnect() {
        manualDisconnect = true
        reconnectJob?.cancel()
        WaymarkMeshService.stop(context)
        com.waymark.meshcore.widget.WaymarkWidgetProvider.updateAll(context)
        scope.launch {
            pollJob?.cancel()
            incomingJob?.cancel()
            stateJob?.cancel()
            transport?.disconnect()
            transport = null
            _connectionState.value = ConnectionState.DISCONNECTED
            _activeTransportType.value = null
            _statusBanner.value = "Disconnected"
        }
    }

    fun autoConnectLastDevice() {
        if (_connectionState.value != ConnectionState.DISCONNECTED) return
        val prefs = _preferences.value
        if (!prefs.autoReconnect) return
        when (prefs.lastTransportType) {
            TransportType.BLE -> {
                val addr = prefs.lastBleAddress ?: return
                val hasPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    ActivityCompat.checkSelfPermission(
                        context,
                        Manifest.permission.BLUETOOTH_CONNECT
                    ) == PackageManager.PERMISSION_GRANTED
                } else true
                if (hasPerm) {
                    connectBle(addr, prefs.lastBleName)
                }
            }
            TransportType.WIFI_TCP -> {
                connectTcp(prefs.lastTcpHost, prefs.lastTcpPort)
            }
            TransportType.USB_SERIAL -> {
                if (UsbSerialTransport.listDevices(context).isNotEmpty()) {
                    connectUsb()
                }
            }
            else -> {}
        }
    }

    private fun startTransport(newTransport: MeshTransport) {
        scope.launch {
            pollJob?.cancel()
            incomingJob?.cancel()
            stateJob?.cancel()
            transport?.disconnect()

            transport = newTransport
            _activeTransportType.value = newTransport.type

            stateJob = launch {
                newTransport.connectionState.collect { st ->
                    if (st != ConnectionState.CONNECTED) {
                        _connectionState.value = st
                        if (st == ConnectionState.DISCONNECTED &&
                            !manualDisconnect &&
                            _preferences.value.autoReconnect &&
                            newTransport.type == TransportType.BLE
                        ) {
                            scheduleBleReconnect()
                        }
                    }
                }
            }
            launch {
                newTransport.statusMessage.collect { msg ->
                    if (msg != null) _statusBanner.value = msg
                }
            }
            incomingJob = launch {
                newTransport.incomingFrames.collect { frame ->
                    handleIncomingFrame(frame)
                }
            }

            val ok = newTransport.connect()
            if (ok) {
                runInitialSync()
            }
        }
    }

    private fun scheduleBleReconnect() {
        if (reconnectJob?.isActive == true) return
        val addr = _preferences.value.lastBleAddress ?: return
        reconnectJob = scope.launch {
            var delayMs = 2000L
            repeat(5) {
                delay(delayMs)
                if (manualDisconnect || _connectionState.value == ConnectionState.CONNECTED) return@launch
                _statusBanner.value = "Reconnecting BLE..."
                val retry = BleTransport(context, addr)
                transport = retry
                incomingJob?.cancel()
                incomingJob = scope.launch { retry.incomingFrames.collect { handleIncomingFrame(it) } }
                if (retry.connect()) {
                    runInitialSync()
                    return@launch
                }
                delayMs = (delayMs * 2).coerceAtMost(20_000L)
            }
        }
    }

    private suspend fun runInitialSync() {
        _connectionState.value = ConnectionState.SYNCING
        _statusBanner.value = "Syncing with radio..."

        // 1. CMD_APP_START -> RESP_CODE_SELF_INFO
        sendCommandAndWait(
            MeshCoreProtocol.buildAppStart("Waymark"),
            setOf(MeshCoreProtocol.RESP_CODE_SELF_INFO, MeshCoreProtocol.RESP_CODE_ERR)
        )

        // 2. CMD_DEVICE_QUERY -> RESP_CODE_DEVICE_INFO
        sendCommandAndWait(
            MeshCoreProtocol.buildDeviceQuery(3),
            setOf(MeshCoreProtocol.RESP_CODE_DEVICE_INFO, MeshCoreProtocol.RESP_CODE_ERR)
        )

        // 3. Query clock drift, then sync device clock
        val timeReply = sendCommandAndWait(
            MeshCoreProtocol.buildGetDeviceTime(),
            setOf(MeshCoreProtocol.RESP_CODE_CURR_TIME, MeshCoreProtocol.RESP_CODE_ERR)
        )
        if (timeReply != null && (timeReply[0].toInt() and 0xFF) == MeshCoreProtocol.RESP_CODE_CURR_TIME && timeReply.size >= 5) {
            val radioSec = java.nio.ByteBuffer.wrap(timeReply).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(1).toLong() and 0xFFFFFFFFL
            _clockDriftSec.value = radioSec - (System.currentTimeMillis() / 1000L)
        }
        val nowSec = System.currentTimeMillis() / 1000L
        sendCommandAndWait(
            MeshCoreProtocol.buildSetDeviceTime(nowSec),
            setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
        )
        _clockDriftSec.value = 0L

        // 4. Sync contacts
        sendCommandAndWait(
            MeshCoreProtocol.buildGetContacts(),
            setOf(MeshCoreProtocol.RESP_CODE_END_OF_CONTACTS, MeshCoreProtocol.RESP_CODE_ERR),
            timeoutMs = 10_000L
        )

        // 5. Fetch all channel slots
        val maxCh = _deviceInfo.value.maxChannels.coerceIn(1, 40)
        for (idx in 0 until maxCh) {
            sendCommandAndWait(
                MeshCoreProtocol.buildGetChannel(idx),
                setOf(MeshCoreProtocol.RESP_CODE_CHANNEL_INFO, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }

        // 6. Drain queued offline messages
        drainQueuedMessages()

        // 7. Battery & stats
        refreshTelemetryAndStats()

        _connectionState.value = ConnectionState.CONNECTED
        _statusBanner.value = "Connected to ${_selfInfo.value.name}"
        if (transport?.type != TransportType.SIMULATED) {
            updateForegroundBanner()
        }

        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(15_000L)
                if (_connectionState.value == ConnectionState.CONNECTED) {
                    refreshTelemetryAndStats()
                }
            }
        }
    }

    private suspend fun drainQueuedMessages() {
        var safety = 0
        while (safety++ < 100) {
            val reply = sendCommandAndWait(
                MeshCoreProtocol.buildSyncNextMessage(),
                setOf(
                    MeshCoreProtocol.RESP_CODE_NO_MORE_MESSAGES,
                    MeshCoreProtocol.RESP_CODE_CONTACT_MSG_RECV,
                    MeshCoreProtocol.RESP_CODE_CONTACT_MSG_RECV_V3,
                    MeshCoreProtocol.RESP_CODE_CHANNEL_MSG_RECV,
                    MeshCoreProtocol.RESP_CODE_CHANNEL_MSG_RECV_V3,
                    MeshCoreProtocol.RESP_CODE_CHANNEL_DATA_RECV,
                    MeshCoreProtocol.RESP_CODE_ERR
                )
            ) ?: break
            val code = reply[0].toInt() and 0xFF
            if (code == MeshCoreProtocol.RESP_CODE_NO_MORE_MESSAGES || code == MeshCoreProtocol.RESP_CODE_ERR) {
                break
            }
        }
    }

    suspend fun refreshTelemetryAndStats() {
        sendCommandAndWait(
            MeshCoreProtocol.buildGetBatteryAndStorage(),
            setOf(MeshCoreProtocol.RESP_CODE_BATT_AND_STORAGE, MeshCoreProtocol.RESP_CODE_ERR)
        )
        sendCommandAndWait(
            MeshCoreProtocol.buildGetStats(MeshCoreProtocol.STATS_TYPE_CORE),
            setOf(MeshCoreProtocol.RESP_CODE_STATS, MeshCoreProtocol.RESP_CODE_ERR)
        )
        sendCommandAndWait(
            MeshCoreProtocol.buildGetStats(MeshCoreProtocol.STATS_TYPE_RADIO),
            setOf(MeshCoreProtocol.RESP_CODE_STATS, MeshCoreProtocol.RESP_CODE_ERR)
        )
        sendCommandAndWait(
            MeshCoreProtocol.buildGetStats(MeshCoreProtocol.STATS_TYPE_PACKETS),
            setOf(MeshCoreProtocol.RESP_CODE_STATS, MeshCoreProtocol.RESP_CODE_ERR)
        )
        if (_connectionState.value == ConnectionState.CONNECTED && transport?.type != TransportType.SIMULATED) {
            updateForegroundBanner()
        }
    }

    private fun updateForegroundBanner() {
        val self = _selfInfo.value
        val batt = _batteryInfo.value
        val core = _coreStats.value
        val radio = _radioStats.value
        val pkts = _packetStats.value
        val upMin = core.uptimeSec / 60
        val upStr = if (upMin >= 60) "${upMin / 60}h ${upMin % 60}m" else "${upMin}m ${core.uptimeSec % 60}s"
        val battStr = if (batt.millivolts > 0) "${batt.percentage}% (${batt.millivolts} mV)" else "Powered"
        val title = "Waymark: Connected (${self.name})"
        val summary = "%.3f MHz • %s • %d nodes".format(self.radioFreqMhz, battStr, _contacts.value.size)
        val details = buildString {
            appendLine("• Battery: $battStr")
            appendLine("• Nodes: ${_contacts.value.size} saved")
            appendLine("• Uptime: $upStr")
            appendLine("• Radio: %.3f MHz • SF%d • Floor %d dBm".format(self.radioFreqMhz, self.radioSf, radio.noiseFloorDbm))
            append("• Traffic: TX ${pkts.packetsSent} / RX ${pkts.packetsRecv}")
        }
        WaymarkMeshService.start(context, title = title, summary = summary, details = details)
        com.waymark.meshcore.widget.WaymarkWidgetProvider.updateAll(context)
    }

    private suspend fun sendCommandAndWait(
        frame: ByteArray,
        expectedCodes: Set<Int>,
        timeoutMs: Long = 5_000L
    ): ByteArray? = cmdMutex.withLock {
        val t = transport ?: return@withLock null
        val deferred = CompletableDeferred<ByteArray>()
        pendingReply = deferred
        expectedResponseCodes = expectedCodes
        val sent = t.sendFrame(frame)
        if (!sent) {
            pendingReply = null
            expectedResponseCodes = emptySet()
            return@withLock null
        }
        val res = withTimeoutOrNull(timeoutMs) { deferred.await() }
        pendingReply = null
        expectedResponseCodes = emptySet()
        res
    }

    // --- Incoming Frame Dispatcher ---

    private fun handleIncomingFrame(frame: ByteArray) {
        if (frame.isEmpty()) return
        val code = frame[0].toInt() and 0xFF

        when (code) {
            MeshCoreProtocol.RESP_CODE_SELF_INFO -> {
                MeshCoreProtocol.parseSelfInfo(frame)?.let { _selfInfo.value = it }
            }
            MeshCoreProtocol.RESP_CODE_DEVICE_INFO -> {
                MeshCoreProtocol.parseDeviceInfo(frame)?.let { _deviceInfo.value = it }
            }
            MeshCoreProtocol.RESP_CODE_CONTACTS_START -> {
                // Contact sync starting
            }
            MeshCoreProtocol.RESP_CODE_CONTACT -> {
                MeshCoreProtocol.parseContact(frame)?.let { c ->
                    val list = _contacts.value.toMutableList()
                    val idx = list.indexOfFirst { it.publicKeyHex == c.publicKeyHex }
                    val merged = if (idx >= 0) {
                        c.copy(
                            isFavorite = list[idx].isFavorite || c.isFavorite,
                            isBlocked = _blockedKeys.value.contains(c.publicKeyHex)
                        )
                    } else {
                        c.copy(isBlocked = _blockedKeys.value.contains(c.publicKeyHex))
                    }
                    if (idx >= 0) list[idx] = merged else list.add(merged)
                    _contacts.value = list
                    persistNow()
                }
            }
            MeshCoreProtocol.RESP_CODE_CHANNEL_INFO -> {
                MeshCoreProtocol.parseChannelInfo(frame)?.let { ch ->
                    val list = _channels.value.toMutableList()
                    val idx = list.indexOfFirst { it.index == ch.index }
                    val muted = _mutedConversations.value.contains("ch:${ch.index}")
                    val updated = ch.copy(isMuted = muted)
                    if (idx >= 0) list[idx] = updated else list.add(updated)
                    _channels.value = list.sortedBy { it.index }
                    persistNow()
                }
            }
            MeshCoreProtocol.RESP_CODE_BATT_AND_STORAGE -> {
                MeshCoreProtocol.parseBatteryAndStorage(frame)?.let { _batteryInfo.value = it }
            }
            MeshCoreProtocol.RESP_CODE_STATS -> {
                when (val s = MeshCoreProtocol.parseStats(frame)) {
                    is CoreStats -> _coreStats.value = s
                    is RadioStats -> {
                        _radioStats.value = s
                        appendSpectrumSample(s.noiseFloorDbm, s.lastRssiDbm, s.lastSnrDb)
                    }
                    is PacketStats -> _packetStats.value = s
                }
            }
            MeshCoreProtocol.RESP_CODE_CONTACT_MSG_RECV,
            MeshCoreProtocol.RESP_CODE_CONTACT_MSG_RECV_V3 -> {
                MeshCoreProtocol.parseContactMessage(frame)?.let { handleContactMessage(it) }
            }
            MeshCoreProtocol.RESP_CODE_CHANNEL_MSG_RECV,
            MeshCoreProtocol.RESP_CODE_CHANNEL_MSG_RECV_V3 -> {
                MeshCoreProtocol.parseChannelMessage(frame)?.let { handleChannelMessage(it) }
            }
            MeshCoreProtocol.RESP_CODE_PRIVATE_KEY -> {
                if (frame.size > 1) {
                    _exportedPrivateKeyHex.value = frame.copyOfRange(1, frame.size).toHexString()
                }
            }
            MeshCoreProtocol.PUSH_CODE_MSG_WAITING -> {
                scope.launch { drainQueuedMessages() }
            }
            MeshCoreProtocol.PUSH_CODE_SEND_CONFIRMED -> {
                if (frame.size >= 5) {
                    val ackHex = frame.copyOfRange(1, 5).toHexString()
                    _messages.update { list ->
                        list.map { m ->
                            if (m.expectedAckHex == ackHex) m.copy(status = MessageStatus.DELIVERED)
                            else m
                        }
                    }
                    persistNow()
                }
            }
            MeshCoreProtocol.PUSH_CODE_ADVERT,
            MeshCoreProtocol.PUSH_CODE_NEW_ADVERT -> {
                if (frame.size >= 33) {
                    val keyHex = frame.copyOfRange(1, 33).toHexString()
                    _contacts.update { list ->
                        list.map { c ->
                            if (c.publicKeyHex == keyHex) {
                                c.copy(lastAdvertTimestamp = System.currentTimeMillis() / 1000L)
                            } else c
                        }
                    }
                }
                // Refresh contacts to capture newly discovered adverts
                scope.launch {
                    sendCommandAndWait(
                        MeshCoreProtocol.buildGetContacts(),
                        setOf(MeshCoreProtocol.RESP_CODE_END_OF_CONTACTS, MeshCoreProtocol.RESP_CODE_ERR)
                    )
                }
            }
            MeshCoreProtocol.PUSH_CODE_LOG_RX_DATA -> {
                MeshCoreProtocol.parseLogRxData(frame)?.let { pkt ->
                    _trafficPackets.update { (listOf(pkt) + it).take(2048) }
                    appendSpectrumSample(_radioStats.value.noiseFloorDbm, pkt.rssiDbm, pkt.snrDb)
                }
            }
            MeshCoreProtocol.PUSH_CODE_STATUS_RESPONSE -> {
                MeshCoreProtocol.parseStatusResponse(frame)?.let { st ->
                    _repeaterStatuses.update { it + (st.pubKeyPrefix to st) }
                }
            }
            MeshCoreProtocol.PUSH_CODE_TELEMETRY_RESPONSE -> {
                if (frame.size > 8) {
                    val prefix = frame.copyOfRange(2, 8).toHexString()
                    val lpp = frame.copyOfRange(8, frame.size)
                    val readings = MeshCoreProtocol.parseCayenneLpp(lpp)
                    _telemetryByNode.update { it + (prefix to readings) }
                }
            }
            MeshCoreProtocol.PUSH_CODE_TRACE_DATA -> {
                MeshCoreProtocol.parseTraceData(frame)?.let { _lastTraceResult.value = it }
            }
            MeshCoreProtocol.PUSH_CODE_LOGIN_SUCCESS -> {
                _repeaterLoginState.update { it + ("last" to "Logged in (admin)") }
            }
            MeshCoreProtocol.PUSH_CODE_LOGIN_FAIL -> {
                _repeaterLoginState.update { it + ("last" to "Login failed") }
            }
        }

        // Complete pending synchronous command if code matches
        val waiter = pendingReply
        if (waiter != null && expectedResponseCodes.contains(code)) {
            waiter.complete(frame)
        }
    }

    private fun appendSpectrumSample(noiseFloor: Int, rssi: Int, snr: Float) {
        val sample = SpectrumSample(System.currentTimeMillis(), noiseFloor, rssi, snr)
        _spectrumSamples.update { (it + sample).takeLast(300) }
    }

    private fun handleContactMessage(msg: MeshCoreProtocol.ReceivedContactMsg) {
        val contact = _contacts.value.firstOrNull {
            it.publicKeyHex.startsWith(msg.pubKeyPrefixHex, ignoreCase = true)
        }
        if (contact != null && _blockedKeys.value.contains(contact.publicKeyHex)) return

        val convId = "dm:${msg.pubKeyPrefixHex.lowercase()}"
        if (msg.txtType == MeshCoreProtocol.TXT_TYPE_CLI_DATA ||
            msg.txtType == MeshCoreProtocol.TXT_TYPE_CLI_COMMAND
        ) {
            _cliOutputs.update { map ->
                val cur = map[msg.pubKeyPrefixHex.lowercase()].orEmpty()
                map + (msg.pubKeyPrefixHex.lowercase() to (cur + msg.text))
            }
            return
        }

        val senderName = contact?.name ?: msg.pubKeyPrefixHex.uppercase()
        val entry = MeshMessage(
            id = "${msg.timestampSec}-${msg.pubKeyPrefixHex}-${msg.text.hashCode()}",
            conversationId = convId,
            senderName = senderName,
            senderKeyPrefix = msg.pubKeyPrefixHex,
            text = msg.text,
            timestampSec = msg.timestampSec,
            isOutgoing = false,
            status = MessageStatus.DELIVERED,
            snrDb = msg.snrDb,
            pathLen = msg.pathLen
        )
        appendMessageIfNew(entry)
    }

    private fun handleChannelMessage(msg: MeshCoreProtocol.ReceivedChannelMsg) {
        val convId = "ch:${msg.channelIdx}"
        val colonIdx = msg.text.indexOf(": ")
        val sender = if (colonIdx in 1..31) msg.text.substring(0, colonIdx) else "Unknown"
        val body = if (colonIdx in 1..31) msg.text.substring(colonIdx + 2) else msg.text

        val entry = MeshMessage(
            id = "${msg.timestampSec}-${msg.channelIdx}-${msg.text.hashCode()}",
            conversationId = convId,
            senderName = sender,
            text = body,
            timestampSec = msg.timestampSec,
            isOutgoing = false,
            status = MessageStatus.DELIVERED,
            snrDb = msg.snrDb,
            pathLen = msg.pathLen
        )
        appendMessageIfNew(entry)
    }

    private fun appendMessageIfNew(msg: MeshMessage) {
        val exists = _messages.value.any {
            it.conversationId == msg.conversationId &&
                it.timestampSec == msg.timestampSec &&
                it.text == msg.text &&
                it.senderName == msg.senderName
        }
        if (exists) return
        _messages.update { it + msg }
        if (!msg.isOutgoing && activeConversationId != msg.conversationId) {
            _unreadCounts.update { map ->
                map + (msg.conversationId to ((map[msg.conversationId] ?: 0) + 1))
            }
            if (!_mutedConversations.value.contains(msg.conversationId)) {
                CarNotificationHelper.showIncomingMessage(context, msg)
            }
        }
        persistNow()
        com.waymark.meshcore.widget.WaymarkWidgetProvider.updateAll(context)
    }

    // --- User Actions ---

    fun setActiveConversation(convId: String?) {
        activeConversationId = convId
        if (convId != null) {
            _unreadCounts.update { it - convId }
            persistNow()
        }
    }

    fun sendChannelMessage(channelIdx: Int, text: String) {
        if (text.isBlank()) return
        scope.launch {
            val parts = MeshCoreProtocol.splitMessageIntoChunks(text.trim())
            for (part in parts) {
                val now = System.currentTimeMillis() / 1000L
                val localMsg = MeshMessage(
                    id = UUID.randomUUID().toString(),
                    conversationId = "ch:$channelIdx",
                    senderName = _selfInfo.value.name,
                    text = part,
                    timestampSec = now,
                    isOutgoing = true,
                    status = MessageStatus.SENDING
                )
                _messages.update { it + localMsg }
                if (transport == null || _connectionState.value == ConnectionState.DISCONNECTED) {
                    _statusBanner.value = "Cannot send: radio not connected"
                    _messages.update { list ->
                        list.map { if (it.id == localMsg.id) it.copy(status = MessageStatus.FAILED) else it }
                    }
                    persistNow()
                    continue
                }
                val reply = sendCommandAndWait(
                    MeshCoreProtocol.buildSendChannelTxtMsg(channelIdx, part, now),
                    setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
                )
                val code = reply?.getOrNull(0)?.toInt()?.and(0xFF)
                val ok = code == MeshCoreProtocol.RESP_CODE_OK
                if (!ok) {
                    _statusBanner.value = when (code) {
                        MeshCoreProtocol.RESP_CODE_ERR -> {
                            val err = reply.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
                            "Send failed: radio error $err"
                        }
                        null -> "Send failed: radio did not respond"
                        else -> "Send failed (code=$code)"
                    }
                }
                _messages.update { list ->
                    list.map {
                        if (it.id == localMsg.id) {
                            it.copy(status = if (ok) MessageStatus.SENT else MessageStatus.FAILED)
                        } else it
                    }
                }
                persistNow()
            }
        }
    }

    fun retryMessage(msg: MeshMessage) {
        if (msg.status != MessageStatus.FAILED) return
        _messages.update { list -> list.filterNot { it.id == msg.id } }
        if (msg.conversationId.startsWith("ch:")) {
            val chIdx = msg.conversationId.removePrefix("ch:").toIntOrNull() ?: 0
            sendChannelMessage(chIdx, msg.text)
        } else if (msg.conversationId.startsWith("dm:")) {
            val prefix = msg.conversationId.removePrefix("dm:")
            val contact = _contacts.value.firstOrNull { it.publicKeyHex.startsWith(prefix, ignoreCase = true) }
            if (contact != null) {
                sendDirectMessage(contact, msg.text)
            }
        }
    }

    fun sendDirectMessage(contact: Contact, text: String) {
        if (text.isBlank()) return
        scope.launch {
            val prefixBytes = contact.publicKeyHex.take(12).hexToByteArray()
            val convId = "dm:${contact.publicKeyHex.take(12).lowercase()}"
            val parts = MeshCoreProtocol.splitMessageIntoChunks(text.trim())
            for (part in parts) {
                val now = System.currentTimeMillis() / 1000L
                val localMsg = MeshMessage(
                    id = UUID.randomUUID().toString(),
                    conversationId = convId,
                    senderName = _selfInfo.value.name,
                    text = part,
                    timestampSec = now,
                    isOutgoing = true,
                    status = MessageStatus.SENDING
                )
                _messages.update { it + localMsg }
                val reply = sendCommandAndWait(
                    MeshCoreProtocol.buildSendTxtMsg(prefixBytes, part, now),
                    setOf(MeshCoreProtocol.RESP_CODE_SENT, MeshCoreProtocol.RESP_CODE_ERR)
                )
                val sentInfo = reply?.let { MeshCoreProtocol.parseMsgSent(it) }
                _messages.update { list ->
                    list.map {
                        if (it.id == localMsg.id) {
                            if (sentInfo != null) {
                                it.copy(
                                    status = MessageStatus.SENT,
                                    expectedAckHex = sentInfo.expectedAckHex
                                )
                            } else {
                                it.copy(status = MessageStatus.FAILED)
                            }
                        } else it
                    }
                }
                persistNow()
            }
        }
    }

    fun addReaction(messageId: String, emoji: String) {
        _messages.update { list ->
            list.map { m ->
                if (m.id == messageId) {
                    val updated = m.reactions.toMutableMap()
                    updated[emoji] = (updated[emoji] ?: 0) + 1
                    m.copy(reactions = updated)
                } else m
            }
        }
        persistNow()
        com.waymark.meshcore.widget.WaymarkWidgetProvider.updateAll(context)
    }

    fun sendSelfAdvert(flood: Boolean = true) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSendSelfAdvert(flood),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            _statusBanner.value = if (flood) "Flood advert sent" else "Zero-hop advert sent"
        }
    }

    fun applyRadioPreset(preset: RadioPreset, txPowerDbm: Int, clientRepeat: Boolean = false) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSetRadioParams(
                    preset.freqMhz, preset.bwKhz, preset.sf, preset.cr, clientRepeat
                ),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            sendCommandAndWait(
                MeshCoreProtocol.buildSetRadioTxPower(txPowerDbm),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            sendCommandAndWait(
                MeshCoreProtocol.buildAppStart("Waymark"),
                setOf(MeshCoreProtocol.RESP_CODE_SELF_INFO, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun setCustomRadio(freqMhz: Double, bwKhz: Double, sf: Int, cr: Int, txPowerDbm: Int, pathHashMode: Int) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSetRadioParams(freqMhz, bwKhz, sf, cr, false),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            sendCommandAndWait(
                MeshCoreProtocol.buildSetRadioTxPower(txPowerDbm),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            sendCommandAndWait(
                MeshCoreProtocol.buildSetPathHashMode(pathHashMode),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            sendCommandAndWait(
                MeshCoreProtocol.buildAppStart("Waymark"),
                setOf(MeshCoreProtocol.RESP_CODE_SELF_INFO, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun setNodeName(name: String) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSetAdvertName(name),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            _selfInfo.update { it.copy(name = name) }
        }
    }

    fun joinHashtagChannel(name: String) {
        val normalized = if (name.startsWith("#")) name else "#$name"
        val secret = MeshCoreProtocol.deriveHashtagChannelSecret(normalized)
        joinChannelWithSecret(normalized, secret)
    }

    fun joinPrivateChannel(name: String, secret16: ByteArray? = null) {
        val key = secret16 ?: ByteArray(16).also { SecureRandom().nextBytes(it) }
        joinChannelWithSecret(name, key)
    }

    private fun joinChannelWithSecret(name: String, secret16: ByteArray) {
        scope.launch {
            val emptySlot = _channels.value.firstOrNull { it.isEmpty }?.index
                ?: _channels.value.size.coerceAtMost(_deviceInfo.value.maxChannels - 1)
            val reply = sendCommandAndWait(
                MeshCoreProtocol.buildSetChannel(emptySlot, name, secret16),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            if (reply != null && (reply[0].toInt() and 0xFF) == MeshCoreProtocol.RESP_CODE_OK) {
                sendCommandAndWait(
                    MeshCoreProtocol.buildGetChannel(emptySlot),
                    setOf(MeshCoreProtocol.RESP_CODE_CHANNEL_INFO, MeshCoreProtocol.RESP_CODE_ERR)
                )
            }
        }
    }

    fun leaveChannel(index: Int) {
        if (index == 0) return
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSetChannel(index, "", ByteArray(16)),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            sendCommandAndWait(
                MeshCoreProtocol.buildGetChannel(index),
                setOf(MeshCoreProtocol.RESP_CODE_CHANNEL_INFO, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun toggleMuteConversation(convId: String) {
        _mutedConversations.update { set ->
            if (set.contains(convId)) set - convId else set + convId
        }
        _channels.update { list ->
            list.map { ch ->
                if ("ch:${ch.index}" == convId) ch.copy(isMuted = _mutedConversations.value.contains(convId))
                else ch
            }
        }
        persistNow()
        com.waymark.meshcore.widget.WaymarkWidgetProvider.updateAll(context)
    }

    fun toggleFavoriteContact(pubKeyHex: String) {
        _contacts.update { list ->
            list.map { if (it.publicKeyHex == pubKeyHex) it.copy(isFavorite = !it.isFavorite) else it }
        }
        persistNow()
        com.waymark.meshcore.widget.WaymarkWidgetProvider.updateAll(context)
    }

    fun toggleBlockContact(pubKeyHex: String) {
        _blockedKeys.update { set ->
            if (set.contains(pubKeyHex)) set - pubKeyHex else set + pubKeyHex
        }
        _contacts.update { list ->
            list.map {
                if (it.publicKeyHex == pubKeyHex) it.copy(isBlocked = _blockedKeys.value.contains(pubKeyHex))
                else it
            }
        }
        persistNow()
        com.waymark.meshcore.widget.WaymarkWidgetProvider.updateAll(context)
    }

    fun removeContact(pubKeyHex: String) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildRemoveContact(pubKeyHex.hexToByteArray()),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            _contacts.update { list -> list.filterNot { it.publicKeyHex == pubKeyHex } }
            persistNow()
        }
    }

    fun resetContactPath(pubKeyHex: String) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildResetPath(pubKeyHex.hexToByteArray()),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            _contacts.update { list ->
                list.map { if (it.publicKeyHex == pubKeyHex) it.copy(outPathLen = 0xFF, outPathHex = "") else it }
            }
        }
    }

    fun tracePathTo(contact: Contact) {
        scope.launch {
            val tag = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
            sendCommandAndWait(
                MeshCoreProtocol.buildSendTracePath(tag),
                setOf(MeshCoreProtocol.RESP_CODE_SENT, MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun loginRepeater(contact: Contact, password: String) {
        scope.launch {
            _repeaterLoginState.update { it + (contact.shortId to "Logging in...") }
            sendCommandAndWait(
                MeshCoreProtocol.buildSendLogin(contact.publicKeyHex.hexToByteArray(), password),
                setOf(MeshCoreProtocol.RESP_CODE_SENT, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun requestRepeaterStatus(contact: Contact) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSendStatusReq(contact.publicKeyHex.hexToByteArray()),
                setOf(MeshCoreProtocol.RESP_CODE_SENT, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun requestTelemetry(contact: Contact) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSendTelemetryReq(contact.publicKeyHex.hexToByteArray()),
                setOf(MeshCoreProtocol.RESP_CODE_SENT, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun sendRemoteCliCommand(contact: Contact, command: String) {
        if (command.isBlank()) return
        scope.launch {
            val prefix = contact.publicKeyHex.take(12).lowercase()
            _cliOutputs.update { map ->
                val cur = map[prefix].orEmpty()
                map + (prefix to (cur + "> $command"))
            }
            sendCommandAndWait(
                MeshCoreProtocol.buildSendTxtMsg(
                    prefix.hexToByteArray(),
                    command.trim(),
                    System.currentTimeMillis() / 1000L,
                    txtType = MeshCoreProtocol.TXT_TYPE_CLI_COMMAND
                ),
                setOf(MeshCoreProtocol.RESP_CODE_SENT, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun setDevicePin(pin: Int) {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSetDevicePin(pin),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun exportPrivateKey() {
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildExportPrivateKey(),
                setOf(MeshCoreProtocol.RESP_CODE_PRIVATE_KEY, MeshCoreProtocol.RESP_CODE_ERR)
            )
        }
    }

    fun importPrivateKey(hexKey: String) {
        scope.launch {
            try {
                val bytes = hexKey.trim().hexToByteArray()
                sendCommandAndWait(
                    MeshCoreProtocol.buildImportPrivateKey(bytes),
                    setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
                )
                _statusBanner.value = "Private key imported"
            } catch (_: Exception) {
                _statusBanner.value = "Invalid hex private key"
            }
        }
    }

    fun syncClockNow() {
        scope.launch {
            val nowSec = System.currentTimeMillis() / 1000L
            sendCommandAndWait(
                MeshCoreProtocol.buildSetDeviceTime(nowSec),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            _clockDriftSec.value = 0L
            _statusBanner.value = "Radio clock synced"
        }
    }

    fun startTrip() {
        activeTripStartMs = System.currentTimeMillis()
        _activeTripPoints.value = _phoneLocation.value?.let {
            listOf(TripPoint(it.first, it.second, 0.0, activeTripStartMs))
        } ?: emptyList()
        _isRecordingTrip.value = true
    }

    fun stopTrip() {
        if (!_isRecordingTrip.value) return
        _isRecordingTrip.value = false
        val pts = _activeTripPoints.value
        if (pts.isNotEmpty()) {
            val endMs = System.currentTimeMillis()
            val trip = TripRecord(
                id = UUID.randomUUID().toString(),
                name = "Trip ${java.text.SimpleDateFormat("MMM d HH:mm", java.util.Locale.getDefault()).format(java.util.Date(activeTripStartMs))}",
                startedAtMs = activeTripStartMs,
                endedAtMs = endMs,
                points = pts
            )
            _trips.update { listOf(trip) + it }
            persistNow()
        }
        _activeTripPoints.value = emptyList()
    }

    fun buildTripGpx(trip: TripRecord): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<gpx version="1.1" creator="Waymark">""")
        appendLine("""  <trk><name>${trip.name}</name><trkseg>""")
        val iso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        trip.points.forEach { pt ->
            appendLine("""    <trkpt lat="${pt.lat}" lon="${pt.lon}"><ele>${pt.altitudeM}</ele><time>${iso.format(java.util.Date(pt.timestampMs))}</time></trkpt>""")
        }
        appendLine("""  </trkseg></trk>""")
        appendLine("""</gpx>""")
    }

    fun startRangeTest(channelIdx: Int = 0, intervalSec: Int = 15) {
        if (_rangeTestActive.value) return
        _rangeTestActive.value = true
        _rangeTestSamples.value = emptyList()
        rangeTestJob = scope.launch {
            var idx = 1
            while (isActive && _rangeTestActive.value) {
                val loc = _phoneLocation.value
                val lat = loc?.first ?: _selfInfo.value.advLat
                val lon = loc?.second ?: _selfInfo.value.advLon
                val grid = MeshCoreProtocol.toMaidenhead(lat, lon)
                sendChannelMessage(channelIdx, "Range #$idx @ $grid")
                val radio = _radioStats.value
                _rangeTestSamples.update {
                    it + RangeTestSample(idx, System.currentTimeMillis(), lat, lon, radio.lastRssiDbm, radio.lastSnrDb)
                }
                idx++
                delay(intervalSec.coerceAtLeast(5) * 1000L)
            }
        }
    }

    fun stopRangeTest() {
        _rangeTestActive.value = false
        rangeTestJob?.cancel()
        rangeTestJob = null
    }

    fun buildRangeTestCsv(): String = buildString {
        appendLine("Index,TimestampMs,Lat,Lon,LastRssiDbm,LastSnrDb")
        _rangeTestSamples.value.forEach { s ->
            appendLine("${s.index},${s.timestampMs},${s.lat},${s.lon},${s.rssiDbm},${s.snrDb}")
        }
    }

    fun startBeacon(channelIdx: Int = 0, intervalMin: Int = 2, customNote: String = "SOS / Check-In") {
        if (_beaconActive.value) return
        _beaconActive.value = true
        beaconJob = scope.launch {
            while (isActive && _beaconActive.value) {
                val loc = _phoneLocation.value
                val lat = loc?.first ?: _selfInfo.value.advLat
                val lon = loc?.second ?: _selfInfo.value.advLon
                val grid = MeshCoreProtocol.toMaidenhead(lat, lon)
                val batt = _batteryInfo.value.percentage
                val msg = "BEACON [$customNote] ${_selfInfo.value.name} | %.5f,%.5f ($grid) | Batt ${batt}%".format(lat, lon)
                sendChannelMessage(channelIdx, msg)
                delay(intervalMin.coerceAtLeast(1) * 60_000L)
            }
        }
    }

    fun stopBeacon() {
        _beaconActive.value = false
        beaconJob?.cancel()
        beaconJob = null
    }

    /**
     * Imports a contact or channel from a scanned QR URI:
     * - meshcore://<64-hex-pubkey>?name=<Name>
     * - meshcore://channel?name=<Name>&key=<32-hex-secret>
     */
    fun importQrPayload(raw: String): String {
        val trimmed = raw.trim()
        return try {
            val uri = android.net.Uri.parse(trimmed)
            if (uri.scheme.equals("meshcore", ignoreCase = true)) {
                if (uri.host.equals("channel", ignoreCase = true)) {
                    val name = uri.getQueryParameter("name") ?: return "Missing channel name"
                    val keyHex = uri.getQueryParameter("key")
                    if (keyHex != null && keyHex.length == 32) {
                        joinPrivateChannel(name, keyHex.hexToByteArray())
                    } else {
                        joinHashtagChannel(name)
                    }
                    "Joined channel $name"
                } else {
                    val pubHex = uri.host ?: return "Invalid contact QR"
                    val name = uri.getQueryParameter("name") ?: pubHex.take(8)
                    val pubBytes = pubHex.hexToByteArray()
                    scope.launch {
                        sendCommandAndWait(
                            MeshCoreProtocol.buildAddUpdateContact(pubBytes, name),
                            setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
                        )
                        sendCommandAndWait(
                            MeshCoreProtocol.buildGetContacts(),
                            setOf(MeshCoreProtocol.RESP_CODE_END_OF_CONTACTS, MeshCoreProtocol.RESP_CODE_ERR)
                        )
                    }
                    "Added contact $name"
                }
            } else if (trimmed.startsWith("#")) {
                joinHashtagChannel(trimmed)
                "Joined $trimmed"
            } else {
                "Unrecognized QR format"
            }
        } catch (_: Exception) {
            "Invalid QR data"
        }
    }

    fun rebootDevice() {
        scope.launch {
            transport?.sendFrame(MeshCoreProtocol.buildReboot())
        }
    }

    fun factoryResetDevice() {
        scope.launch {
            transport?.sendFrame(MeshCoreProtocol.buildFactoryReset())
            disconnect()
        }
    }

    fun syncPhoneGpsToRadio() {
        val loc = _phoneLocation.value ?: return
        scope.launch {
            sendCommandAndWait(
                MeshCoreProtocol.buildSetAdvertLatLon(loc.first, loc.second),
                setOf(MeshCoreProtocol.RESP_CODE_OK, MeshCoreProtocol.RESP_CODE_ERR)
            )
            _selfInfo.update { it.copy(advLat = loc.first, advLon = loc.second) }
            _statusBanner.value = "Phone GPS synced to radio"
        }
    }

    @SuppressLint("MissingPermission")
    fun startLocationUpdates() {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        if (locationListener != null) return
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                _phoneLocation.value = location.latitude to location.longitude
                if (_isRecordingTrip.value) {
                    _activeTripPoints.update {
                        it + TripPoint(location.latitude, location.longitude, location.altitude, System.currentTimeMillis())
                    }
                }
            }
        }
        locationListener = listener
        try {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let {
                _phoneLocation.value = it.latitude to it.longitude
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000L, 5f, listener)
        } catch (_: Exception) {
        }
    }

    fun updatePrefs(transform: (AppPreferences) -> AppPreferences) {
        _preferences.update(transform)
        persistNow()
        com.waymark.meshcore.widget.WaymarkWidgetProvider.updateAll(context)
    }
}
