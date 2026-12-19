package com.waymark.meshcore.transport

import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.NodeType
import com.waymark.meshcore.model.TransportType
import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.protocol.hexToByteArray
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/**
 * Interactive MeshCore + Waymark Companion Radio Simulator so the entire app
 * (dashboard, chats, spectrum, repeaters, map, compass, Android Auto)
 * can be exercised without physical LoRa hardware.
 */
class SimulatedTransport : MeshTransport {

    override val type = TransportType.SIMULATED

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState = _connectionState.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val incomingFrames = _incomingFrames.asSharedFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    override val statusMessage = _statusMessage.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var simJob: Job? = null

    private var nodeName = "Wio L2 Pro (Sim)"
    private var freqMhz = 910.525
    private var bwKhz = 62.5
    private var sf = 7
    private var cr = 5
    private var txPower = 22
    private var lat = 47.6062
    private var lon = -122.3321

    private val simContacts = listOf(
        SimNode("a1b2c3d4e5f60102030405060708090a0b0c0d0e0f101112131415161718191a", "Alice-Mobile", NodeType.CHAT.code, 47.6125, -122.3450, 0xFF),
        SimNode("b2c3d4e5f6070102030405060708090a0b0c0d0e0f101112131415161718191b", "Cascade-RPT01", NodeType.REPEATER.code, 47.6410, -122.3010, 1),
        SimNode("c3d4e5f607080102030405060708090a0b0c0d0e0f101112131415161718191c", "Summit-Room", NodeType.ROOM.code, 47.5890, -122.2880, 2),
        SimNode("d4e5f60708090102030405060708090a0b0c0d0e0f101112131415161718191d", "Bob-TDeck", NodeType.CHAT.code, 47.5980, -122.3520, 1)
    )

    private data class SimNode(
        val keyHex: String,
        val name: String,
        val type: Int,
        val lat: Double,
        val lon: Double,
        val pathLen: Int
    )

    private val queuedMsgs = ArrayDeque<ByteArray>()

    override suspend fun connect(): Boolean {
        _connectionState.value = ConnectionState.CONNECTING
        _statusMessage.value = "Starting Waymark simulator..."
        delay(250)
        val now = (System.currentTimeMillis() / 1000L).toInt()
        queuedMsgs.clear()
        queuedMsgs.addLast(buildChannelMsgV3(0, 7.5f, now - 180, "Alice-Mobile: Morning mesh check from Kerry Park!"))
        queuedMsgs.addLast(buildChannelMsgV3(0, 5.0f, now - 95, "Bob-TDeck: Loud and clear on 910.525 MHz"))
        queuedMsgs.addLast(buildContactMsgV3("a1b2c3d4e5f6", 9.25f, now - 45, "Hey! Testing Waymark Android link."))

        _connectionState.value = ConnectionState.CONNECTED
        _statusMessage.value = "Simulated Waymark node active"

        simJob?.cancel()
        simJob = scope.launch {
            while (isActive) {
                delay(2200)
                val noise = -119 + Random.nextInt(-2, 4)
                val rssi = -102 + Random.nextInt(-10, 15)
                val snr = Random.nextInt(12, 44) // /4 dB
                val raw = byteArrayOf(0x15, 0x01, Random.nextInt(0, 255).toByte(), 0x42, 0x43, 0x44)
                val frame = ByteArray(3 + raw.size).apply {
                    this[0] = MeshCoreProtocol.PUSH_CODE_LOG_RX_DATA.toByte()
                    this[1] = snr.toByte()
                    this[2] = rssi.toByte()
                    System.arraycopy(raw, 0, this, 3, raw.size)
                }
                _incomingFrames.tryEmit(frame)
            }
        }
        return true
    }

    override suspend fun sendFrame(frame: ByteArray): Boolean {
        if (frame.isEmpty()) return false
        val cmd = frame[0].toInt() and 0xFF
        scope.launch {
            delay(60)
            handleCommand(cmd, frame)
        }
        return true
    }

    private suspend fun handleCommand(cmd: Int, frame: ByteArray) {
        when (cmd) {
            MeshCoreProtocol.CMD_APP_START -> emitSelfInfo()
            MeshCoreProtocol.CMD_DEVICE_QUERY -> emitDeviceInfo()
            MeshCoreProtocol.CMD_SET_DEVICE_TIME -> emitOk()
            MeshCoreProtocol.CMD_GET_CONTACTS -> {
                _incomingFrames.tryEmit(byteArrayOf(MeshCoreProtocol.RESP_CODE_CONTACTS_START.toByte(), 0, 0, 0, 0))
                val now = System.currentTimeMillis() / 1000L
                simContacts.forEach { n ->
                    _incomingFrames.tryEmit(buildContactFrame(n, now - 120))
                }
                _incomingFrames.tryEmit(
                    ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN)
                        .put(MeshCoreProtocol.RESP_CODE_END_OF_CONTACTS.toByte())
                        .putInt(now.toInt()).array()
                )
            }
            MeshCoreProtocol.CMD_GET_CHANNEL -> {
                val idx = frame.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
                when (idx) {
                    0 -> emitChannelInfo(0, "Public", "8b3387e9c5cdea6ac9e5edbaa115cd72".hexToByteArray())
                    1 -> emitChannelInfo(1, "#waymark", MeshCoreProtocol.deriveHashtagChannelSecret("#waymark"))
                    else -> emitChannelInfo(idx, "", ByteArray(16))
                }
            }
            MeshCoreProtocol.CMD_SET_CHANNEL -> emitOk()
            MeshCoreProtocol.CMD_SYNC_NEXT_MESSAGE -> {
                val next = queuedMsgs.removeFirstOrNull()
                if (next != null) _incomingFrames.tryEmit(next)
                else _incomingFrames.tryEmit(byteArrayOf(MeshCoreProtocol.RESP_CODE_NO_MORE_MESSAGES.toByte()))
            }
            MeshCoreProtocol.CMD_GET_BATT_AND_STORAGE -> {
                val bb = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.RESP_CODE_BATT_AND_STORAGE.toByte())
                    putShort(4085.toShort())
                    putInt(1420)
                    putInt(16384)
                }
                _incomingFrames.tryEmit(bb.array())
            }
            MeshCoreProtocol.CMD_GET_STATS -> {
                val sub = frame.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
                emitStats(sub)
            }
            MeshCoreProtocol.CMD_SEND_CHANNEL_TXT_MSG -> emitOk()
            MeshCoreProtocol.CMD_SEND_TXT_MSG -> {
                val txtType = frame.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
                val ackTag = Random.nextInt()
                val sent = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.RESP_CODE_SENT.toByte())
                    put(0.toByte())
                    putInt(ackTag)
                    putInt(1800)
                }
                _incomingFrames.tryEmit(sent.array())
                if (txtType == MeshCoreProtocol.TXT_TYPE_PLAIN) {
                    delay(450)
                    val ack = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN).apply {
                        put(MeshCoreProtocol.PUSH_CODE_SEND_CONFIRMED.toByte())
                        putInt(ackTag)
                        putShort(0)
                    }
                    _incomingFrames.tryEmit(ack.array())
                } else {
                    // Simulated CLI reply
                    delay(500)
                    val prefix = frame.copyOfRange(7, 13).joinToString("") { "%02x".format(it) }
                    val now = (System.currentTimeMillis() / 1000L).toInt()
                    _incomingFrames.tryEmit(buildContactMsgV3(prefix, 8.0f, now, "OK (Waymark Sim Repeater)"))
                }
            }
            MeshCoreProtocol.CMD_SEND_LOGIN -> {
                val sent = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.RESP_CODE_SENT.toByte())
                    put(0.toByte())
                    putInt(1234)
                    putInt(2000)
                }
                _incomingFrames.tryEmit(sent.array())
                delay(400)
                _incomingFrames.tryEmit(byteArrayOf(MeshCoreProtocol.PUSH_CODE_LOGIN_SUCCESS.toByte(), 0x03))
            }
            MeshCoreProtocol.CMD_SEND_STATUS_REQ -> {
                val sent = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.RESP_CODE_SENT.toByte())
                    put(0.toByte())
                    putInt(2234)
                    putInt(2000)
                }
                _incomingFrames.tryEmit(sent.array())
                delay(400)
                val prefix = frame.copyOfRange(1, 7)
                val bb = ByteBuffer.allocate(56).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.PUSH_CODE_STATUS_RESPONSE.toByte())
                    put(0)
                    put(prefix)
                    putShort(4120.toShort()) // batt
                    putShort(1.toShort()) // queue
                    putShort((-117).toShort()) // nf
                    putShort((-84).toShort()) // rssi
                    putInt(1842) // rx
                    putInt(619) // tx
                    putInt(420) // tx air
                    putInt(86420) // uptime
                    putInt(200); putInt(419); putInt(1200); putInt(642); putInt(12); putInt(3); putInt(980)
                }
                _incomingFrames.tryEmit(bb.array())
            }
            MeshCoreProtocol.CMD_SEND_TELEMETRY_REQ -> {
                val sent = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.RESP_CODE_SENT.toByte())
                    put(0.toByte())
                    putInt(3234)
                    putInt(2000)
                }
                _incomingFrames.tryEmit(sent.array())
                delay(450)
                val prefix = frame.copyOfRange(4, 10)
                // CayenneLPP: ch1 Temp 21.4C, ch2 Humidity 58.0%, ch3 Voltage 4.12V
                val lpp = byteArrayOf(
                    0x01, 103, 0x00, 0xD6.toByte(),
                    0x02, 104, 0x74,
                    0x03, 116, 0x01, 0x9C.toByte()
                )
                val resp = ByteArray(8 + lpp.size).apply {
                    this[0] = MeshCoreProtocol.PUSH_CODE_TELEMETRY_RESPONSE.toByte()
                    System.arraycopy(prefix, 0, this, 2, 6)
                    System.arraycopy(lpp, 0, this, 8, lpp.size)
                }
                _incomingFrames.tryEmit(resp)
            }
            MeshCoreProtocol.CMD_SEND_TRACE_PATH -> {
                val bb = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
                val tag = bb.getInt(1)
                val resp = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.PUSH_CODE_TRACE_DATA.toByte())
                    put(0)
                    put(2) // path_len
                    put(0) // flags (1-byte hash)
                    putInt(tag)
                    putInt(0)
                    put(0xB2.toByte())
                    put(0xC3.toByte())
                    put((8.5f * 4).toInt().toByte())
                    put((6.0f * 4).toInt().toByte())
                    put((9.0f * 4).toInt().toByte())
                }
                delay(350)
                _incomingFrames.tryEmit(resp.array())
            }
            MeshCoreProtocol.CMD_SET_RADIO_PARAMS -> {
                val bb = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
                freqMhz = bb.getInt(1) / 1000.0
                bwKhz = bb.getInt(5) / 1000.0
                sf = frame[9].toInt() and 0xFF
                cr = frame[10].toInt() and 0xFF
                emitOk()
            }
            MeshCoreProtocol.CMD_SET_RADIO_TX_POWER -> {
                txPower = frame[1].toInt()
                emitOk()
            }
            MeshCoreProtocol.CMD_SET_ADVERT_NAME -> {
                nodeName = frame.copyOfRange(1, frame.size).toString(Charsets.UTF_8)
                emitOk()
            }
            MeshCoreProtocol.CMD_SET_ADVERT_LATLON -> {
                val bb = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
                lat = bb.getInt(1) / 1e6
                lon = bb.getInt(5) / 1e6
                emitOk()
            }
            else -> emitOk()
        }
    }

    private fun emitOk() {
        _incomingFrames.tryEmit(byteArrayOf(MeshCoreProtocol.RESP_CODE_OK.toByte()))
    }

    private fun emitSelfInfo() {
        val nameBytes = nodeName.toByteArray(Charsets.UTF_8)
        val bb = ByteBuffer.allocate(58 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(MeshCoreProtocol.RESP_CODE_SELF_INFO.toByte())
            put(1.toByte()) // CHAT
            put(txPower.toByte())
            put(22.toByte())
            put("0102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f20".hexToByteArray())
            putInt((lat * 1e6).toInt())
            putInt((lon * 1e6).toInt())
            put(1.toByte()) // multiAcks
            put(1.toByte()) // advLocPolicy
            put(0x15.toByte()) // telemetry
            put(0.toByte()) // manualAdd
            putInt((freqMhz * 1000).toInt())
            putInt((bwKhz * 1000).toInt())
            put(sf.toByte())
            put(cr.toByte())
            put(nameBytes)
        }
        _incomingFrames.tryEmit(bb.array())
    }

    private fun emitDeviceInfo() {
        val bb = ByteBuffer.allocate(82).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(MeshCoreProtocol.RESP_CODE_DEVICE_INFO.toByte())
            put(14.toByte()) // fwVer
            put(50.toByte()) // maxContacts * 2 = 100
            put(8.toByte())  // maxChannels
            putInt(123456)   // BLE PIN
            put("Waymark142".toByteArray().copyOf(12))
            put("Wio Tracker L2 Pro".toByteArray().copyOf(40))
            put("v1.12.0-Waymark".toByteArray().copyOf(20))
            put(0.toByte())
            put(0.toByte())
        }
        _incomingFrames.tryEmit(bb.array())
    }

    private fun emitChannelInfo(idx: Int, name: String, secret16: ByteArray) {
        val out = ByteArray(50)
        out[0] = MeshCoreProtocol.RESP_CODE_CHANNEL_INFO.toByte()
        out[1] = idx.toByte()
        val nb = name.toByteArray(Charsets.UTF_8)
        System.arraycopy(nb, 0, out, 2, minOf(nb.size, 31))
        System.arraycopy(secret16, 0, out, 34, 16)
        _incomingFrames.tryEmit(out)
    }

    private fun emitStats(sub: Int) {
        when (sub) {
            MeshCoreProtocol.STATS_TYPE_CORE -> {
                val bb = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.RESP_CODE_STATS.toByte())
                    put(0.toByte())
                    putShort(4085.toShort())
                    putInt(14250)
                    putShort(0)
                    put(0.toByte())
                }
                _incomingFrames.tryEmit(bb.array())
            }
            MeshCoreProtocol.STATS_TYPE_RADIO -> {
                val bb = ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.RESP_CODE_STATS.toByte())
                    put(1.toByte())
                    putShort((-118).toShort())
                    put((-88).toByte())
                    put((8.5f * 4).toInt().toByte())
                    putInt(124)
                    putInt(540)
                }
                _incomingFrames.tryEmit(bb.array())
            }
            MeshCoreProtocol.STATS_TYPE_PACKETS -> {
                val bb = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(MeshCoreProtocol.RESP_CODE_STATS.toByte())
                    put(2.toByte())
                    putInt(1240); putInt(312); putInt(190); putInt(122); putInt(880); putInt(360); putInt(14)
                }
                _incomingFrames.tryEmit(bb.array())
            }
        }
    }

    private fun buildContactFrame(node: SimNode, lastAdvert: Long): ByteArray {
        return ByteBuffer.allocate(148).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(MeshCoreProtocol.RESP_CODE_CONTACT.toByte())
            put(node.keyHex.hexToByteArray())
            put(node.type.toByte())
            put(0.toByte())
            put(node.pathLen.toByte())
            put(ByteArray(64))
            put(node.name.toByteArray(Charsets.UTF_8).copyOf(32))
            putInt(lastAdvert.toInt())
            putInt((node.lat * 1e6).toInt())
            putInt((node.lon * 1e6).toInt())
            putInt(lastAdvert.toInt())
        }.array()
    }

    private fun buildChannelMsgV3(chIdx: Int, snrDb: Float, ts: Int, text: String): ByteArray {
        val tb = text.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(11 + tb.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(MeshCoreProtocol.RESP_CODE_CHANNEL_MSG_RECV_V3.toByte())
            put((snrDb * 4).toInt().toByte())
            putShort(0)
            put(chIdx.toByte())
            put(1.toByte())
            put(0.toByte())
            putInt(ts)
            put(tb)
        }.array()
    }

    private fun buildContactMsgV3(prefixHex: String, snrDb: Float, ts: Int, text: String): ByteArray {
        val tb = text.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(20 + tb.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(MeshCoreProtocol.RESP_CODE_CONTACT_MSG_RECV_V3.toByte())
            put((snrDb * 4).toInt().toByte())
            putShort(0)
            put(prefixHex.hexToByteArray().copyOf(6))
            put(1.toByte())
            put(0.toByte())
            putInt(ts)
            put(tb)
        }.array()
    }

    override suspend fun disconnect() {
        simJob?.cancel()
        _connectionState.value = ConnectionState.DISCONNECTED
    }
}
