package com.waymark.meshcore.meshtastic

import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * Meshtastic Companion Protobuf Protocol + BLE/Serial/TCP Framing.
 */
object MeshtasticProto {

    // Meshtastic BLE GATT UUIDs
    val BLE_SERVICE_UUID: UUID = UUID.fromString("6ba1b218-15a8-461f-9fa8-5dcae273eafd")
    val BLE_TORADIO_UUID: UUID = UUID.fromString("f75c76d2-129e-4dad-a1dd-7866124401e7")
    val BLE_FROMRADIO_UUID: UUID = UUID.fromString("2c55e69e-4993-11ed-b878-0242ac120002")
    val BLE_FROMNUM_UUID: UUID = UUID.fromString("ed9da18c-a800-4f66-a670-aa7547e34453")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val DEFAULT_TCP_PORT = 4403
    const val BROADCAST_NODE_NUM = 0xFFFFFFFFL

    // Meshtastic PortNums
    const val PORT_TEXT_MESSAGE = 1
    const val PORT_POSITION = 3
    const val PORT_NODEINFO = 4
    const val PORT_ROUTING = 5
    const val PORT_ADMIN = 6
    const val PORT_TELEMETRY = 67
    const val PORT_TRACEROUTE = 70

    data class MeshNode(
        val nodeNum: Long,
        val userId: String,
        val longName: String,
        val shortName: String,
        val hwModel: Int = 0,
        val latitude: Double = 0.0,
        val longitude: Double = 0.0,
        val altitudeM: Int = 0,
        val snrDb: Float? = null,
        val lastHeardSec: Long = 0L,
        val hopsAway: Int = 0,
        val batteryPct: Int? = null,
        val voltageV: Float? = null,
        val channelUtil: Float? = null,
        val airUtilTx: Float? = null,
        val temperatureC: Float? = null
    ) {
        val nodeIdHex: String
            get() = userId.ifEmpty { "!%08x".format(nodeNum) }
    }

    data class MeshChannel(
        val index: Int,
        val name: String,
        val role: Int // 0=DISABLED, 1=PRIMARY, 2=SECONDARY
    ) {
        val displayName: String
            get() = when {
                name.isNotBlank() -> name
                role == 1 -> "LongFast (Primary)"
                else -> "Channel $index"
            }
    }

    data class ChatMessage(
        val id: Long,
        val fromNodeNum: Long,
        val toNodeNum: Long,
        val channelIndex: Int,
        val text: String,
        val timestampSec: Long,
        val isOutgoing: Boolean,
        val rxSnr: Float? = null,
        val rxRssi: Int? = null
    ) {
        val isDirect: Boolean
            get() = toNodeNum != BROADCAST_NODE_NUM
    }

    sealed interface FromRadioEvent {
        data class MyInfo(val myNodeNum: Long, val rebootCount: Int) : FromRadioEvent
        data class Node(val node: MeshNode) : FromRadioEvent
        data class Channel(val channel: MeshChannel) : FromRadioEvent
        data class TextMsg(val message: ChatMessage) : FromRadioEvent
        data class PositionUpdate(val nodeNum: Long, val lat: Double, val lon: Double, val altM: Int) : FromRadioEvent
        data class TelemetryUpdate(
            val nodeNum: Long,
            val batteryPct: Int?,
            val voltageV: Float?,
            val channelUtil: Float?,
            val airUtilTx: Float?,
            val tempC: Float?
        ) : FromRadioEvent
        data class ConfigComplete(val configId: Long) : FromRadioEvent
        data class MqttProxyMsg(
            val topic: String,
            val data: ByteArray,
            val text: String,
            val retained: Boolean
        ) : FromRadioEvent
    }

    // --- Serial / TCP Stream Framing (0x94 0xC3 + uint16_be length) ---

    fun encodeStreamFrame(protoPayload: ByteArray): ByteArray {
        val len = protoPayload.size
        val out = ByteArray(4 + len)
        out[0] = 0x94.toByte()
        out[1] = 0xC3.toByte()
        out[2] = ((len ushr 8) and 0xFF).toByte()
        out[3] = (len and 0xFF).toByte()
        System.arraycopy(protoPayload, 0, out, 4, len)
        return out
    }

    class StreamFrameDecoder {
        private val buffer = ByteArrayOutputStream()

        fun feed(chunk: ByteArray): List<ByteArray> {
            buffer.write(chunk)
            val bytes = buffer.toByteArray()
            val frames = mutableListOf<ByteArray>()
            var pos = 0

            while (pos + 4 <= bytes.size) {
                if ((bytes[pos].toInt() and 0xFF) != 0x94 || (bytes[pos + 1].toInt() and 0xFF) != 0xC3) {
                    pos++
                    continue
                }
                val len = ((bytes[pos + 2].toInt() and 0xFF) shl 8) or (bytes[pos + 3].toInt() and 0xFF)
                if (len <= 0 || len > 512) {
                    pos += 2
                    continue
                }
                if (pos + 4 + len > bytes.size) break
                frames.add(bytes.copyOfRange(pos + 4, pos + 4 + len))
                pos += 4 + len
            }

            if (pos > 0) {
                val rem = if (pos < bytes.size) bytes.copyOfRange(pos, bytes.size) else ByteArray(0)
                buffer.reset()
                buffer.write(rem)
            }
            return frames
        }

        fun reset() = buffer.reset()
    }

    // --- ToRadio Builders ---

    fun buildWantConfig(configId: Long = 12345L): ByteArray {
        return ProtoWire.Writer().apply {
            writeUInt32(3, configId)
        }.toByteArray()
    }

    fun buildTextMessage(
        text: String,
        toNodeNum: Long = BROADCAST_NODE_NUM,
        channelIndex: Int = 0,
        packetId: Int = (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
        hopLimit: Int = 3
    ): ByteArray {
        val dataBytes = ProtoWire.Writer().apply {
            writeInt32(1, PORT_TEXT_MESSAGE)
            writeBytes(2, text.toByteArray(Charsets.UTF_8))
        }.toByteArray()

        val packetBytes = ProtoWire.Writer().apply {
            writeFixed32(2, toNodeNum.toInt())
            writeUInt32(3, channelIndex.toLong())
            writeBytes(4, dataBytes)
            writeFixed32(6, packetId)
            writeUInt32(9, hopLimit.toLong())
            writeBool(10, true)
        }.toByteArray()

        return ProtoWire.Writer().apply {
            writeBytes(1, packetBytes)
        }.toByteArray()
    }

    fun buildTracerouteRequest(
        toNodeNum: Long,
        packetId: Int = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
    ): ByteArray {
        val dataBytes = ProtoWire.Writer().apply {
            writeInt32(1, PORT_TRACEROUTE)
            writeBytes(2, ByteArray(0))
            writeBool(3, true) // want_response
        }.toByteArray()

        val packetBytes = ProtoWire.Writer().apply {
            writeFixed32(2, toNodeNum.toInt())
            writeBytes(4, dataBytes)
            writeFixed32(6, packetId)
            writeUInt32(9, 5L)
        }.toByteArray()

        return ProtoWire.Writer().apply {
            writeBytes(1, packetBytes)
        }.toByteArray()
    }

    fun buildMqttProxyToRadio(topic: String, data: ByteArray, retained: Boolean = false): ByteArray {
        val proxy = ProtoWire.Writer().apply {
            writeString(1, topic)
            writeBytes(2, data)
            writeBool(4, retained)
        }.toByteArray()
        return ProtoWire.Writer().apply {
            writeBytes(5, proxy)
        }.toByteArray()
    }

    fun buildSetMqttModuleConfig(
        myNodeNum: Long,
        enabled: Boolean,
        address: String,
        username: String,
        password: String,
        encryptionEnabled: Boolean,
        rootTopic: String,
        proxyToClientEnabled: Boolean
    ): ByteArray {
        val mqttCfg = ProtoWire.Writer().apply {
            writeBool(1, enabled)
            writeString(2, address)
            writeString(3, username)
            writeString(4, password)
            writeBool(5, encryptionEnabled)
            writeString(8, rootTopic)
            writeBool(9, proxyToClientEnabled)
        }.toByteArray()

        val moduleCfg = ProtoWire.Writer().apply {
            writeBytes(5, mqttCfg) // ModuleConfig.mqtt = 5
        }.toByteArray()

        val adminMsg = ProtoWire.Writer().apply {
            writeBytes(34, moduleCfg) // AdminMessage.set_module_config = 34
        }.toByteArray()

        val dataBytes = ProtoWire.Writer().apply {
            writeInt32(1, PORT_ADMIN)
            writeBytes(2, adminMsg)
            writeBool(3, true)
        }.toByteArray()

        val packetBytes = ProtoWire.Writer().apply {
            writeFixed32(2, myNodeNum.toInt())
            writeBytes(4, dataBytes)
            writeFixed32(6, (System.currentTimeMillis() and 0x7FFFFFFF).toInt())
            writeBool(10, true)
        }.toByteArray()

        return ProtoWire.Writer().apply {
            writeBytes(1, packetBytes)
        }.toByteArray()
    }

    // --- FromRadio Decoder ---

    fun decodeFromRadio(data: ByteArray): List<FromRadioEvent> {
        val events = mutableListOf<FromRadioEvent>()
        val fields = ProtoWire.readFields(data)
        for (f in fields) {
            when (f.number) {
                2 -> decodeMeshPacket(f.bytes)?.let { events.add(it) }
                3 -> {
                    val infoFields = ProtoWire.readFields(f.bytes)
                    val myNum = infoFields.firstOrNull { it.number == 1 }?.varint ?: 0L
                    val reboots = infoFields.firstOrNull { it.number == 8 }?.varint?.toInt() ?: 0
                    events.add(FromRadioEvent.MyInfo(myNum and 0xFFFFFFFFL, reboots))
                }
                4 -> decodeNodeInfo(f.bytes)?.let { events.add(FromRadioEvent.Node(it)) }
                7 -> events.add(FromRadioEvent.ConfigComplete(f.varint))
                10 -> decodeChannel(f.bytes)?.let { events.add(FromRadioEvent.Channel(it)) }
                12 -> {
                    val mf = ProtoWire.readFields(f.bytes)
                    val topic = mf.firstOrNull { it.number == 1 }?.asString ?: ""
                    val payload = mf.firstOrNull { it.number == 2 }?.bytes ?: ByteArray(0)
                    val text = mf.firstOrNull { it.number == 3 }?.asString ?: ""
                    val retained = (mf.firstOrNull { it.number == 4 }?.varint ?: 0L) != 0L
                    events.add(FromRadioEvent.MqttProxyMsg(topic, payload, text, retained))
                }
            }
        }
        return events
    }

    private fun decodeNodeInfo(bytes: ByteArray): MeshNode? {
        val fields = ProtoWire.readFields(bytes)
        val num = fields.firstOrNull { it.number == 1 }?.varint?.and(0xFFFFFFFFL) ?: return null
        var userId = ""
        var longName = "!%08x".format(num)
        var shortName = longName.takeLast(4)
        var hwModel = 0
        var lat = 0.0
        var lon = 0.0
        var altM = 0
        var batt: Int? = null
        var voltage: Float? = null
        var chUtil: Float? = null
        var airTx: Float? = null

        val userField = fields.firstOrNull { it.number == 2 }
        if (userField != null) {
            for (uf in ProtoWire.readFields(userField.bytes)) {
                when (uf.number) {
                    1 -> userId = uf.asString
                    2 -> if (uf.asString.isNotBlank()) longName = uf.asString
                    3 -> if (uf.asString.isNotBlank()) shortName = uf.asString
                    5 -> hwModel = uf.varint.toInt()
                }
            }
        }

        val posField = fields.firstOrNull { it.number == 3 }
        if (posField != null) {
            for (pf in ProtoWire.readFields(posField.bytes)) {
                when (pf.number) {
                    1 -> lat = pf.fixed32 * 1e-7
                    2 -> lon = pf.fixed32 * 1e-7
                    3 -> altM = pf.varint.toInt()
                }
            }
        }

        val snr = fields.firstOrNull { it.number == 4 }?.asFloat
        val lastHeard = fields.firstOrNull { it.number == 5 }?.fixed32?.toLong()?.and(0xFFFFFFFFL) ?: 0L
        val hopsAway = fields.firstOrNull { it.number == 9 }?.varint?.toInt() ?: 0

        val dmField = fields.firstOrNull { it.number == 6 }
        if (dmField != null) {
            for (df in ProtoWire.readFields(dmField.bytes)) {
                when (df.number) {
                    1 -> batt = df.varint.toInt()
                    2 -> voltage = df.asFloat
                    3 -> chUtil = df.asFloat
                    4 -> airTx = df.asFloat
                }
            }
        }

        return MeshNode(
            nodeNum = num,
            userId = userId,
            longName = longName,
            shortName = shortName,
            hwModel = hwModel,
            latitude = lat,
            longitude = lon,
            altitudeM = altM,
            snrDb = snr,
            lastHeardSec = lastHeard,
            hopsAway = hopsAway,
            batteryPct = batt,
            voltageV = voltage,
            channelUtil = chUtil,
            airUtilTx = airTx
        )
    }

    private fun decodeChannel(bytes: ByteArray): MeshChannel? {
        val fields = ProtoWire.readFields(bytes)
        val idx = fields.firstOrNull { it.number == 1 }?.varint?.toInt() ?: 0
        val role = fields.firstOrNull { it.number == 3 }?.varint?.toInt() ?: 0
        var name = ""
        val settingsField = fields.firstOrNull { it.number == 2 }
        if (settingsField != null) {
            for (sf in ProtoWire.readFields(settingsField.bytes)) {
                if (sf.number == 3) name = sf.asString
            }
        }
        return MeshChannel(idx, name, role)
    }

    private fun decodeMeshPacket(bytes: ByteArray): FromRadioEvent? {
        val fields = ProtoWire.readFields(bytes)
        val from = fields.firstOrNull { it.number == 1 }?.fixed32?.toLong()?.and(0xFFFFFFFFL) ?: 0L
        val to = fields.firstOrNull { it.number == 2 }?.fixed32?.toLong()?.and(0xFFFFFFFFL) ?: BROADCAST_NODE_NUM
        val ch = fields.firstOrNull { it.number == 3 }?.varint?.toInt() ?: 0
        val id = fields.firstOrNull { it.number == 6 }?.fixed32?.toLong()?.and(0xFFFFFFFFL) ?: 0L
        val rxTime = fields.firstOrNull { it.number == 7 }?.fixed32?.toLong()?.and(0xFFFFFFFFL)
            ?: (System.currentTimeMillis() / 1000L)
        val rxSnr = fields.firstOrNull { it.number == 8 }?.asFloat
        val rxRssi = fields.firstOrNull { it.number == 12 }?.varint?.toInt()

        val decodedField = fields.firstOrNull { it.number == 4 } ?: return null
        val dataFields = ProtoWire.readFields(decodedField.bytes)
        val portNum = dataFields.firstOrNull { it.number == 1 }?.varint?.toInt() ?: 0
        val payload = dataFields.firstOrNull { it.number == 2 }?.bytes ?: ByteArray(0)

        return when (portNum) {
            PORT_TEXT_MESSAGE -> {
                val text = payload.toString(Charsets.UTF_8)
                FromRadioEvent.TextMsg(
                    ChatMessage(
                        id = id,
                        fromNodeNum = from,
                        toNodeNum = to,
                        channelIndex = ch,
                        text = text,
                        timestampSec = rxTime,
                        isOutgoing = false,
                        rxSnr = rxSnr,
                        rxRssi = rxRssi
                    )
                )
            }
            PORT_POSITION -> {
                val pf = ProtoWire.readFields(payload)
                val lat = (pf.firstOrNull { it.number == 1 }?.fixed32 ?: 0) * 1e-7
                val lon = (pf.firstOrNull { it.number == 2 }?.fixed32 ?: 0) * 1e-7
                val alt = pf.firstOrNull { it.number == 3 }?.varint?.toInt() ?: 0
                FromRadioEvent.PositionUpdate(from, lat, lon, alt)
            }
            PORT_TELEMETRY -> {
                val tf = ProtoWire.readFields(payload)
                var batt: Int? = null
                var volt: Float? = null
                var chUtil: Float? = null
                var airTx: Float? = null
                var tempC: Float? = null
                tf.firstOrNull { it.number == 2 }?.let { dm ->
                    for (df in ProtoWire.readFields(dm.bytes)) {
                        when (df.number) {
                            1 -> batt = df.varint.toInt()
                            2 -> volt = df.asFloat
                            3 -> chUtil = df.asFloat
                            4 -> airTx = df.asFloat
                        }
                    }
                }
                tf.firstOrNull { it.number == 3 }?.let { em ->
                    for (ef in ProtoWire.readFields(em.bytes)) {
                        if (ef.number == 1) tempC = ef.asFloat
                    }
                }
                FromRadioEvent.TelemetryUpdate(from, batt, volt, chUtil, airTx, tempC)
            }
            else -> null
        }
    }
}
