package com.waymark.meshcore.meshtastic

import android.content.Context
import com.waymark.meshcore.model.ConnectionState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class MeshtasticRepository(context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val bleScanner = MeshtasticBleScanner(context)
    private val appContext = context.applicationContext

    private var transport: MeshtasticTransport? = null
    private var incomingJob: Job? = null
    private var stateJob: Job? = null

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState = _connectionState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>("Meshtastic disconnected")
    val statusBanner = _statusBanner.asStateFlow()

    private val _myNodeNum = MutableStateFlow(0L)
    val myNodeNum = _myNodeNum.asStateFlow()

    private val _nodes = MutableStateFlow<List<MeshtasticProto.MeshNode>>(emptyList())
    val nodes = _nodes.asStateFlow()

    private val _channels = MutableStateFlow<List<MeshtasticProto.MeshChannel>>(
        listOf(MeshtasticProto.MeshChannel(0, "LongFast", 1))
    )
    val channels = _channels.asStateFlow()

    private val _messages = MutableStateFlow<List<MeshtasticProto.ChatMessage>>(emptyList())
    val messages = _messages.asStateFlow()

    private val _mqttLog = MutableStateFlow<List<String>>(emptyList())
    val mqttLog = _mqttLog.asStateFlow()

    val mqttClient = MeshtasticMqttClient { topic, payload, retained ->
        _mqttLog.update { (listOf("↓ $topic (${payload.size}B)") + it).take(50) }
        scope.launch {
            transport?.sendToRadio(MeshtasticProto.buildMqttProxyToRadio(topic, payload, retained))
        }
    }

    fun connectBle(address: String) {
        bleScanner.stopScan()
        startTransport(MeshtasticBleTransport(appContext, address))
    }

    fun connectTcp(host: String, port: Int = MeshtasticProto.DEFAULT_TCP_PORT) {
        startTransport(MeshtasticTcpTransport(host, port))
    }

    fun connectSimulated() {
        startTransport(MeshtasticSimulatedTransport())
    }

    fun disconnect() {
        scope.launch {
            incomingJob?.cancel()
            stateJob?.cancel()
            transport?.disconnect()
            transport = null
            _connectionState.value = ConnectionState.DISCONNECTED
            _statusBanner.value = "Meshtastic disconnected"
        }
    }

    private fun startTransport(t: MeshtasticTransport) {
        scope.launch {
            incomingJob?.cancel()
            stateJob?.cancel()
            transport?.disconnect()
            transport = t

            stateJob = launch {
                t.connectionState.collect { st ->
                    if (st != ConnectionState.CONNECTED) _connectionState.value = st
                }
            }
            launch {
                t.statusMessage.collect { msg -> if (msg != null) _statusBanner.value = msg }
            }
            incomingJob = launch {
                t.incomingPackets.collect { bytes ->
                    MeshtasticProto.decodeFromRadio(bytes).forEach { handleEvent(it) }
                }
            }

            if (t.connect()) {
                _connectionState.value = ConnectionState.SYNCING
                _statusBanner.value = "Requesting Meshtastic config..."
                t.sendToRadio(MeshtasticProto.buildWantConfig())
            }
        }
    }

    private fun handleEvent(ev: MeshtasticProto.FromRadioEvent) {
        when (ev) {
            is MeshtasticProto.FromRadioEvent.MyInfo -> _myNodeNum.value = ev.myNodeNum
            is MeshtasticProto.FromRadioEvent.Node -> {
                _nodes.update { list ->
                    val idx = list.indexOfFirst { it.nodeNum == ev.node.nodeNum }
                    if (idx >= 0) list.toMutableList().apply { set(idx, ev.node) }
                    else list + ev.node
                }
            }
            is MeshtasticProto.FromRadioEvent.Channel -> {
                if (ev.channel.role != 0) {
                    _channels.update { list ->
                        val idx = list.indexOfFirst { it.index == ev.channel.index }
                        if (idx >= 0) list.toMutableList().apply { set(idx, ev.channel) }
                        else (list + ev.channel).sortedBy { it.index }
                    }
                }
            }
            is MeshtasticProto.FromRadioEvent.TextMsg -> {
                _messages.update { list ->
                    if (list.any { it.id == ev.message.id && it.text == ev.message.text }) list
                    else list + ev.message
                }
            }
            is MeshtasticProto.FromRadioEvent.PositionUpdate -> {
                _nodes.update { list ->
                    list.map {
                        if (it.nodeNum == ev.nodeNum) it.copy(latitude = ev.lat, longitude = ev.lon, altitudeM = ev.altM)
                        else it
                    }
                }
            }
            is MeshtasticProto.FromRadioEvent.TelemetryUpdate -> {
                _nodes.update { list ->
                    list.map {
                        if (it.nodeNum == ev.nodeNum) {
                            it.copy(
                                batteryPct = ev.batteryPct ?: it.batteryPct,
                                voltageV = ev.voltageV ?: it.voltageV,
                                channelUtil = ev.channelUtil ?: it.channelUtil,
                                airUtilTx = ev.airUtilTx ?: it.airUtilTx,
                                temperatureC = ev.tempC ?: it.temperatureC
                            )
                        } else it
                    }
                }
            }
            is MeshtasticProto.FromRadioEvent.ConfigComplete -> {
                _connectionState.value = ConnectionState.CONNECTED
                _statusBanner.value = "Meshtastic connected (${_nodes.value.size} nodes)"
            }
            is MeshtasticProto.FromRadioEvent.MqttProxyMsg -> {
                val data = if (ev.data.isNotEmpty()) ev.data else ev.text.toByteArray(Charsets.UTF_8)
                _mqttLog.update { (listOf("↑ ${ev.topic} (${data.size}B)") + it).take(50) }
                mqttClient.publish(ev.topic, data, ev.retained)
            }
        }
    }

    fun applyMqttConfig(
        enabled: Boolean,
        address: String,
        username: String,
        password: String,
        encryptionEnabled: Boolean,
        rootTopic: String,
        proxyToClientEnabled: Boolean
    ) {
        scope.launch {
            val myNum = _myNodeNum.value
            if (myNum != 0L) {
                transport?.sendToRadio(
                    MeshtasticProto.buildSetMqttModuleConfig(
                        myNodeNum = myNum,
                        enabled = enabled,
                        address = address,
                        username = username,
                        password = password,
                        encryptionEnabled = encryptionEnabled,
                        rootTopic = rootTopic,
                        proxyToClientEnabled = proxyToClientEnabled
                    )
                )
                _statusBanner.value = "Sent MQTT config to node"
            }
            if (enabled && proxyToClientEnabled) {
                val subTopic = "${rootTopic.trimEnd('/')}/2/e/#"
                mqttClient.connect(address, 1883, username, password, subTopic)
            } else {
                mqttClient.disconnect()
            }
        }
    }

    fun sendChannelMessage(channelIdx: Int, text: String) {
        if (text.isBlank()) return
        scope.launch {
            val packetId = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
            val local = MeshtasticProto.ChatMessage(
                id = packetId.toLong(),
                fromNodeNum = _myNodeNum.value,
                toNodeNum = MeshtasticProto.BROADCAST_NODE_NUM,
                channelIndex = channelIdx,
                text = text.trim(),
                timestampSec = System.currentTimeMillis() / 1000L,
                isOutgoing = true
            )
            _messages.update { it + local }
            transport?.sendToRadio(
                MeshtasticProto.buildTextMessage(text.trim(), MeshtasticProto.BROADCAST_NODE_NUM, channelIdx, packetId)
            )
        }
    }

    fun sendTraceroute(nodeNum: Long) {
        scope.launch {
            transport?.sendToRadio(MeshtasticProto.buildTracerouteRequest(nodeNum))
            _statusBanner.value = "Traceroute sent to !%08x".format(nodeNum)
        }
    }
}
