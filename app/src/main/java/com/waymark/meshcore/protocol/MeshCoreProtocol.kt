package com.waymark.meshcore.protocol

import com.waymark.meshcore.model.*
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.*

/**
 * MeshCore Companion Radio Protocol v1.12+ (with Waymark firmware compatibility).
 * All multi-byte integers in MeshCore frames are little-endian unless noted (CayenneLPP is big-endian).
 */
object MeshCoreProtocol {

    // BLE Nordic UART Service UUIDs
    val BLE_SERVICE_UUID: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    val BLE_RX_CHAR_UUID: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E") // App -> Firmware
    val BLE_TX_CHAR_UUID: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E") // Firmware -> App
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Command codes (App -> Firmware)
    const val CMD_APP_START = 1
    const val CMD_SEND_TXT_MSG = 2
    const val CMD_SEND_CHANNEL_TXT_MSG = 3
    const val CMD_GET_CONTACTS = 4
    const val CMD_GET_DEVICE_TIME = 5
    const val CMD_SET_DEVICE_TIME = 6
    const val CMD_SEND_SELF_ADVERT = 7
    const val CMD_SET_ADVERT_NAME = 8
    const val CMD_ADD_UPDATE_CONTACT = 9
    const val CMD_SYNC_NEXT_MESSAGE = 10
    const val CMD_SET_RADIO_PARAMS = 11
    const val CMD_SET_RADIO_TX_POWER = 12
    const val CMD_RESET_PATH = 13
    const val CMD_SET_ADVERT_LATLON = 14
    const val CMD_REMOVE_CONTACT = 15
    const val CMD_SHARE_CONTACT = 16
    const val CMD_EXPORT_CONTACT = 17
    const val CMD_IMPORT_CONTACT = 18
    const val CMD_REBOOT = 19
    const val CMD_GET_BATT_AND_STORAGE = 20
    const val CMD_SET_TUNING_PARAMS = 21
    const val CMD_DEVICE_QUERY = 22
    const val CMD_EXPORT_PRIVATE_KEY = 23
    const val CMD_IMPORT_PRIVATE_KEY = 24
    const val CMD_SEND_RAW_DATA = 25
    const val CMD_SEND_LOGIN = 26
    const val CMD_SEND_STATUS_REQ = 27
    const val CMD_HAS_CONNECTION = 28
    const val CMD_LOGOUT = 29
    const val CMD_GET_CONTACT_BY_KEY = 30
    const val CMD_GET_CHANNEL = 31
    const val CMD_SET_CHANNEL = 32
    const val CMD_SIGN_START = 33
    const val CMD_SIGN_DATA = 34
    const val CMD_SIGN_FINISH = 35
    const val CMD_SEND_TRACE_PATH = 36
    const val CMD_SET_DEVICE_PIN = 37
    const val CMD_SET_OTHER_PARAMS = 38
    const val CMD_SEND_TELEMETRY_REQ = 39
    const val CMD_GET_CUSTOM_VARS = 40
    const val CMD_SET_CUSTOM_VAR = 41
    const val CMD_GET_ADVERT_PATH = 42
    const val CMD_GET_TUNING_PARAMS = 43
    const val CMD_SEND_BINARY_REQ = 50
    const val CMD_FACTORY_RESET = 51
    const val CMD_SEND_PATH_DISCOVERY_REQ = 52
    const val CMD_SET_FLOOD_SCOPE_KEY = 54
    const val CMD_SEND_CONTROL_DATA = 55
    const val CMD_GET_STATS = 56
    const val CMD_SEND_ANON_REQ = 57
    const val CMD_SET_AUTOADD_CONFIG = 58
    const val CMD_GET_AUTOADD_CONFIG = 59
    const val CMD_GET_ALLOWED_REPEAT_FREQ = 60
    const val CMD_SET_PATH_HASH_MODE = 61
    const val CMD_SEND_CHANNEL_DATA = 62
    const val CMD_SET_DEFAULT_FLOOD_SCOPE = 63
    const val CMD_GET_DEFAULT_FLOOD_SCOPE = 64
    const val CMD_SEND_RAW_PACKET = 65
    const val CMD_RUN_CLI_COMMAND = 66

    // Stats sub-types
    const val STATS_TYPE_CORE = 0
    const val STATS_TYPE_RADIO = 1
    const val STATS_TYPE_PACKETS = 2

    // Text types
    const val TXT_TYPE_PLAIN = 0
    const val TXT_TYPE_CLI_DATA = 1
    const val TXT_TYPE_CLI_COMMAND = 2

    // Response codes (Firmware -> App)
    const val RESP_CODE_OK = 0
    const val RESP_CODE_ERR = 1
    const val RESP_CODE_CONTACTS_START = 2
    const val RESP_CODE_CONTACT = 3
    const val RESP_CODE_END_OF_CONTACTS = 4
    const val RESP_CODE_SELF_INFO = 5
    const val RESP_CODE_SENT = 6
    const val RESP_CODE_CONTACT_MSG_RECV = 7
    const val RESP_CODE_CHANNEL_MSG_RECV = 8
    const val RESP_CODE_CURR_TIME = 9
    const val RESP_CODE_NO_MORE_MESSAGES = 10
    const val RESP_CODE_EXPORT_CONTACT = 11
    const val RESP_CODE_BATT_AND_STORAGE = 12
    const val RESP_CODE_DEVICE_INFO = 13
    const val RESP_CODE_PRIVATE_KEY = 14
    const val RESP_CODE_DISABLED = 15
    const val RESP_CODE_CONTACT_MSG_RECV_V3 = 16
    const val RESP_CODE_CHANNEL_MSG_RECV_V3 = 17
    const val RESP_CODE_CHANNEL_INFO = 18
    const val RESP_CODE_SIGN_START = 19
    const val RESP_CODE_SIGNATURE = 20
    const val RESP_CODE_CUSTOM_VARS = 21
    const val RESP_CODE_ADVERT_PATH = 22
    const val RESP_CODE_TUNING_PARAMS = 23
    const val RESP_CODE_STATS = 24
    const val RESP_CODE_AUTOADD_CONFIG = 25
    const val RESP_ALLOWED_REPEAT_FREQ = 26
    const val RESP_CODE_CHANNEL_DATA_RECV = 27
    const val RESP_CODE_DEFAULT_FLOOD_SCOPE = 28
    const val RESP_CODE_CLI_REPLY = 29

    // Async Push codes (Firmware -> App)
    const val PUSH_CODE_ADVERT = 0x80
    const val PUSH_CODE_PATH_UPDATED = 0x81
    const val PUSH_CODE_SEND_CONFIRMED = 0x82
    const val PUSH_CODE_MSG_WAITING = 0x83
    const val PUSH_CODE_RAW_DATA = 0x84
    const val PUSH_CODE_LOGIN_SUCCESS = 0x85
    const val PUSH_CODE_LOGIN_FAIL = 0x86
    const val PUSH_CODE_STATUS_RESPONSE = 0x87
    const val PUSH_CODE_LOG_RX_DATA = 0x88
    const val PUSH_CODE_TRACE_DATA = 0x89
    const val PUSH_CODE_NEW_ADVERT = 0x8A
    const val PUSH_CODE_TELEMETRY_RESPONSE = 0x8B
    const val PUSH_CODE_BINARY_RESPONSE = 0x8C
    const val PUSH_CODE_PATH_DISCOVERY_RESPONSE = 0x8D
    const val PUSH_CODE_CONTROL_DATA = 0x8E
    const val PUSH_CODE_CONTACT_DELETED = 0x8F
    const val PUSH_CODE_CONTACTS_FULL = 0x90

    // Error codes
    const val ERR_CODE_UNSUPPORTED_CMD = 1
    const val ERR_CODE_NOT_FOUND = 2
    const val ERR_CODE_TABLE_FULL = 3
    const val ERR_CODE_BAD_STATE = 4
    const val ERR_CODE_FILE_IO_ERROR = 5
    const val ERR_CODE_ILLEGAL_ARG = 6

    const val PUB_KEY_SIZE = 32
    const val MAX_PATH_SIZE = 64
    const val MAX_MSG_CHARS = 133

    // --- Command Builders ---

    fun buildAppStart(appName: String = "Waymark"): ByteArray {
        val nameBytes = appName.toByteArray(Charsets.UTF_8)
        return ByteArray(8 + nameBytes.size).apply {
            this[0] = CMD_APP_START.toByte()
            // Bytes 1..7 reserved (0x00), byte 7 = 0x03 app protocol ver hint
            this[7] = 0x03
            System.arraycopy(nameBytes, 0, this, 8, nameBytes.size)
        }
    }

    fun buildDeviceQuery(protocolVer: Int = 3): ByteArray =
        byteArrayOf(CMD_DEVICE_QUERY.toByte(), protocolVer.toByte())

    fun buildGetContacts(sinceTimestamp: Long = 0L): ByteArray {
        return if (sinceTimestamp <= 0L) {
            byteArrayOf(CMD_GET_CONTACTS.toByte())
        } else {
            ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(CMD_GET_CONTACTS.toByte())
                putInt(sinceTimestamp.toInt())
            }.array()
        }
    }

    fun buildSetDeviceTime(unixSeconds: Long): ByteArray =
        ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(CMD_SET_DEVICE_TIME.toByte())
            putInt(unixSeconds.toInt())
        }.array()

    fun buildGetDeviceTime(): ByteArray = byteArrayOf(CMD_GET_DEVICE_TIME.toByte())

    fun buildSendSelfAdvert(flood: Boolean = true): ByteArray =
        byteArrayOf(CMD_SEND_SELF_ADVERT.toByte(), if (flood) 1 else 0)

    fun buildSetAdvertName(name: String): ByteArray {
        val nameBytes = name.toByteArray(Charsets.UTF_8).take(31).toByteArray()
        return byteArrayOf(CMD_SET_ADVERT_NAME.toByte()) + nameBytes
    }

    fun buildSetAdvertLatLon(lat: Double, lon: Double): ByteArray =
        ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(CMD_SET_ADVERT_LATLON.toByte())
            putInt((lat * 1e6).roundToInt())
            putInt((lon * 1e6).roundToInt())
        }.array()

    fun buildSyncNextMessage(): ByteArray = byteArrayOf(CMD_SYNC_NEXT_MESSAGE.toByte())

    fun buildGetBatteryAndStorage(): ByteArray = byteArrayOf(CMD_GET_BATT_AND_STORAGE.toByte())

    fun buildGetStats(statsType: Int): ByteArray =
        byteArrayOf(CMD_GET_STATS.toByte(), statsType.toByte())

    fun buildGetChannel(index: Int): ByteArray =
        byteArrayOf(CMD_GET_CHANNEL.toByte(), index.toByte())

    fun buildSetChannel(index: Int, name: String, secret16: ByteArray): ByteArray {
        require(secret16.size == 16) { "Channel secret must be 16 bytes" }
        val out = ByteArray(50)
        out[0] = CMD_SET_CHANNEL.toByte()
        out[1] = index.toByte()
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        System.arraycopy(nameBytes, 0, out, 2, minOf(nameBytes.size, 31))
        System.arraycopy(secret16, 0, out, 34, 16)
        return out
    }

    fun buildSendChannelTxtMsg(channelIdx: Int, text: String, timestampSec: Long): ByteArray {
        val textBytes = text.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(7 + textBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(CMD_SEND_CHANNEL_TXT_MSG.toByte())
            put(TXT_TYPE_PLAIN.toByte())
            put(channelIdx.toByte())
            putInt(timestampSec.toInt())
            put(textBytes)
        }.array()
    }

    fun buildSendTxtMsg(
        pubKeyPrefix6: ByteArray,
        text: String,
        timestampSec: Long,
        txtType: Int = TXT_TYPE_PLAIN,
        attempt: Int = 0
    ): ByteArray {
        require(pubKeyPrefix6.size >= 6) { "Need at least 6 bytes of public key prefix" }
        val textBytes = text.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(13 + textBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(CMD_SEND_TXT_MSG.toByte())
            put(txtType.toByte())
            put(attempt.toByte())
            putInt(timestampSec.toInt())
            put(pubKeyPrefix6, 0, 6)
            put(textBytes)
        }.array()
    }

    fun buildSetRadioParams(
        freqMhz: Double,
        bwKhz: Double,
        sf: Int,
        cr: Int,
        clientRepeat: Boolean = false
    ): ByteArray = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
        put(CMD_SET_RADIO_PARAMS.toByte())
        putInt((freqMhz * 1000.0).roundToInt())
        putInt((bwKhz * 1000.0).roundToInt())
        put(sf.toByte())
        put(cr.toByte())
        put(if (clientRepeat) 1.toByte() else 0.toByte())
    }.array()

    fun buildSetRadioTxPower(powerDbm: Int): ByteArray =
        byteArrayOf(CMD_SET_RADIO_TX_POWER.toByte(), powerDbm.toByte())

    fun buildSetPathHashMode(mode: Int): ByteArray =
        byteArrayOf(CMD_SET_PATH_HASH_MODE.toByte(), 0, mode.toByte())

    fun buildSetOtherParams(
        manualAddContacts: Boolean,
        telemetryModeEnv: Int = 0,
        telemetryModeLoc: Int = 0,
        telemetryModeBase: Int = 0,
        advLocPolicy: Int = 0,
        multiAcks: Int = 0
    ): ByteArray {
        val telemetryBitfield = ((telemetryModeEnv and 0x03) shl 4) or
            ((telemetryModeLoc and 0x03) shl 2) or
            (telemetryModeBase and 0x03)
        return byteArrayOf(
            CMD_SET_OTHER_PARAMS.toByte(),
            if (manualAddContacts) 1 else 0,
            telemetryBitfield.toByte(),
            advLocPolicy.toByte(),
            multiAcks.toByte()
        )
    }

    fun buildResetPath(pubKey32: ByteArray): ByteArray =
        byteArrayOf(CMD_RESET_PATH.toByte()) + pubKey32.copyOf(PUB_KEY_SIZE)

    fun buildRemoveContact(pubKey32: ByteArray): ByteArray =
        byteArrayOf(CMD_REMOVE_CONTACT.toByte()) + pubKey32.copyOf(PUB_KEY_SIZE)

    fun buildShareContact(pubKey32: ByteArray): ByteArray =
        byteArrayOf(CMD_SHARE_CONTACT.toByte()) + pubKey32.copyOf(PUB_KEY_SIZE)

    fun buildExportContact(pubKey32: ByteArray? = null): ByteArray =
        if (pubKey32 == null) byteArrayOf(CMD_EXPORT_CONTACT.toByte())
        else byteArrayOf(CMD_EXPORT_CONTACT.toByte()) + pubKey32.copyOf(PUB_KEY_SIZE)

    fun buildImportContact(contactBytes: ByteArray): ByteArray =
        byteArrayOf(CMD_IMPORT_CONTACT.toByte()) + contactBytes

    fun buildAddUpdateContact(
        pubKey32: ByteArray,
        name: String,
        type: Int = NodeType.CHAT.code,
        flags: Int = 0,
        outPathLen: Int = 0xFF
    ): ByteArray {
        val out = ByteArray(140)
        out[0] = CMD_ADD_UPDATE_CONTACT.toByte()
        System.arraycopy(pubKey32, 0, out, 1, minOf(pubKey32.size, PUB_KEY_SIZE))
        out[33] = type.toByte()
        out[34] = flags.toByte()
        out[35] = outPathLen.toByte()
        val nb = name.toByteArray(Charsets.UTF_8)
        System.arraycopy(nb, 0, out, 100, minOf(nb.size, 31))
        return out
    }

    fun buildSendLogin(pubKey32: ByteArray, password: String): ByteArray =
        byteArrayOf(CMD_SEND_LOGIN.toByte()) +
            pubKey32.copyOf(PUB_KEY_SIZE) +
            password.toByteArray(Charsets.UTF_8)

    fun buildLogout(pubKey32: ByteArray): ByteArray =
        byteArrayOf(CMD_LOGOUT.toByte()) + pubKey32.copyOf(PUB_KEY_SIZE)

    fun buildSendStatusReq(pubKey32: ByteArray): ByteArray =
        byteArrayOf(CMD_SEND_STATUS_REQ.toByte()) + pubKey32.copyOf(PUB_KEY_SIZE)

    fun buildSendTelemetryReq(pubKey32: ByteArray, mask: Int = 0xFF): ByteArray =
        byteArrayOf(CMD_SEND_TELEMETRY_REQ.toByte(), 0, 0, 0) + pubKey32.copyOf(PUB_KEY_SIZE)

    fun buildSendPathDiscoveryReq(pubKey32: ByteArray): ByteArray =
        byteArrayOf(CMD_SEND_PATH_DISCOVERY_REQ.toByte(), 0) + pubKey32.copyOf(PUB_KEY_SIZE)

    fun buildSendTracePath(tag: Int, authCode: Int = 0, flags: Int = 0, pathHashes: ByteArray = byteArrayOf()): ByteArray =
        ByteBuffer.allocate(10 + pathHashes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(CMD_SEND_TRACE_PATH.toByte())
            putInt(tag)
            putInt(authCode)
            put(flags.toByte())
            put(pathHashes)
        }.array()

    fun buildSetDevicePin(pin: Int): ByteArray =
        ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(CMD_SET_DEVICE_PIN.toByte())
            putInt(pin)
        }.array()

    fun buildReboot(): ByteArray =
        byteArrayOf(CMD_REBOOT.toByte()) + "reboot".toByteArray(Charsets.US_ASCII)

    fun buildFactoryReset(): ByteArray =
        byteArrayOf(CMD_FACTORY_RESET.toByte()) + "reset".toByteArray(Charsets.US_ASCII)

    fun buildExportPrivateKey(): ByteArray = byteArrayOf(CMD_EXPORT_PRIVATE_KEY.toByte())

    fun buildImportPrivateKey(key64: ByteArray): ByteArray =
        byteArrayOf(CMD_IMPORT_PRIVATE_KEY.toByte()) + key64

    fun buildRunCliCommand(cmd: String): ByteArray =
        byteArrayOf(CMD_RUN_CLI_COMMAND.toByte()) + cmd.toByteArray(Charsets.UTF_8)

    // --- Serial / TCP Stream Framing ---
    // Outbound (App -> Radio): '>' (0x3E) + uint16_le(len) + payload
    // Inbound  (Radio -> App): '<' (0x3C) + uint16_le(len) + payload

    fun encodeSerialFrame(payload: ByteArray): ByteArray =
        ByteBuffer.allocate(3 + payload.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put('>'.code.toByte())
            putShort(payload.size.toShort())
            put(payload)
        }.array()

    class SerialFrameDecoder {
        private val buffer = ByteArrayOutputStream()

        fun feed(chunk: ByteArray): List<ByteArray> {
            buffer.write(chunk)
            val frames = mutableListOf<ByteArray>()
            var bytes = buffer.toByteArray()
            var pos = 0

            while (pos < bytes.size) {
                // Find '<' (0x3C) frame start marker
                if (bytes[pos] != '<'.code.toByte()) {
                    pos++
                    continue
                }
                if (pos + 3 > bytes.size) break
                val len = (bytes[pos + 1].toInt() and 0xFF) or ((bytes[pos + 2].toInt() and 0xFF) shl 8)
                if (len <= 0 || len > 1024) {
                    pos++
                    continue
                }
                if (pos + 3 + len > bytes.size) break
                frames.add(bytes.copyOfRange(pos + 3, pos + 3 + len))
                pos += 3 + len
            }

            if (pos > 0) {
                val remaining = if (pos < bytes.size) bytes.copyOfRange(pos, bytes.size) else ByteArray(0)
                buffer.reset()
                buffer.write(remaining)
            }
            return frames
        }

        fun reset() = buffer.reset()
    }

    // --- Response Parsers ---

    fun parseSelfInfo(data: ByteArray): SelfInfo? {
        if (data.size < 58 || (data[0].toInt() and 0xFF) != RESP_CODE_SELF_INFO) return null
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val advType = data[1].toInt() and 0xFF
        val txPower = data[2].toInt()
        val maxTxPower = data[3].toInt()
        val pubKeyHex = data.copyOfRange(4, 36).toHexString()
        val lat = bb.getInt(36) / 1e6
        val lon = bb.getInt(40) / 1e6
        val multiAcks = data[44].toInt() and 0xFF
        val advLocPolicy = data[45].toInt() and 0xFF
        val telemetryMode = data[46].toInt() and 0xFF
        val manualAdd = (data[47].toInt() and 0xFF) > 0
        val freq = (bb.getInt(48).toLong() and 0xFFFFFFFFL) / 1000.0
        val bw = (bb.getInt(52).toLong() and 0xFFFFFFFFL) / 1000.0
        val sf = data[56].toInt() and 0xFF
        val cr = data[57].toInt() and 0xFF
        val name = if (data.size > 58) {
            data.copyOfRange(58, data.size).toString(Charsets.UTF_8).trimEnd('\u0000').trim()
        } else "Waymark Node"

        return SelfInfo(
            advType = advType,
            txPower = txPower,
            maxTxPower = maxTxPower,
            publicKeyHex = pubKeyHex,
            advLat = lat,
            advLon = lon,
            multiAcks = multiAcks,
            advLocPolicy = advLocPolicy,
            telemetryModeEnv = (telemetryMode shr 4) and 0x03,
            telemetryModeLoc = (telemetryMode shr 2) and 0x03,
            telemetryModeBase = telemetryMode and 0x03,
            manualAddContacts = manualAdd,
            radioFreqMhz = freq,
            radioBwKhz = bw,
            radioSf = sf,
            radioCr = cr,
            name = name.ifEmpty { "Waymark Node" }
        )
    }

    fun parseDeviceInfo(data: ByteArray): DeviceInfo? {
        if (data.size < 2 || (data[0].toInt() and 0xFF) != RESP_CODE_DEVICE_INFO) return null
        val fwVer = data[1].toInt() and 0xFF
        if (fwVer < 3 || data.size < 80) return DeviceInfo(fwVer = fwVer)
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val maxContacts = (data[2].toInt() and 0xFF) * 2
        val maxChannels = data[3].toInt() and 0xFF
        val blePin = bb.getInt(4).toLong() and 0xFFFFFFFFL
        val fwBuild = data.copyOfRange(8, 20).toString(Charsets.UTF_8).trimEnd('\u0000').trim()
        val model = data.copyOfRange(20, 60).toString(Charsets.UTF_8).trimEnd('\u0000').trim()
        val version = data.copyOfRange(60, 80).toString(Charsets.UTF_8).trimEnd('\u0000').trim()
        val clientRepeat = data.size > 80 && (data[80].toInt() and 0xFF) != 0
        val pathHashMode = if (data.size > 81) (data[81].toInt() and 0xFF) else 0
        return DeviceInfo(
            fwVer = fwVer,
            maxContacts = maxContacts,
            maxChannels = maxChannels,
            blePin = blePin,
            fwBuild = fwBuild,
            model = model,
            version = version,
            clientRepeat = clientRepeat,
            pathHashMode = pathHashMode
        )
    }

    fun parseContact(data: ByteArray): Contact? {
        // 1 + 32 + 1 + 1 + 1 + 64 + 32 + 4 + 4 + 4 + 4 = 148 bytes
        if (data.size < 144 || (data[0].toInt() and 0xFF) != RESP_CODE_CONTACT) return null
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val pubKeyHex = data.copyOfRange(1, 33).toHexString()
        val type = data[33].toInt() and 0xFF
        val flags = data[34].toInt() and 0xFF
        val outPathLen = data[35].toInt() and 0xFF
        val pathByteCount = if (outPathLen == 0xFF) 0 else minOf(outPathLen and 0x3F, MAX_PATH_SIZE)
        val outPathHex = data.copyOfRange(36, 36 + pathByteCount).toHexString()
        val name = data.copyOfRange(100, 132).toString(Charsets.UTF_8)
            .substringBefore('\u0000').trim()
        val lastAdvert = bb.getInt(132).toLong() and 0xFFFFFFFFL
        val lat = bb.getInt(136) / 1e6
        val lon = bb.getInt(140) / 1e6
        val lastMod = if (data.size >= 148) (bb.getInt(144).toLong() and 0xFFFFFFFFL) else 0L

        return Contact(
            publicKeyHex = pubKeyHex,
            name = name.ifEmpty { pubKeyHex.take(8).uppercase() },
            type = type,
            flags = flags,
            outPathLen = outPathLen,
            outPathHex = outPathHex,
            lastAdvertTimestamp = lastAdvert,
            latitude = lat,
            longitude = lon,
            lastMod = lastMod,
            isFavorite = (flags and 0x01) != 0
        )
    }

    fun parseChannelInfo(data: ByteArray): Channel? {
        if (data.size < 50 || (data[0].toInt() and 0xFF) != RESP_CODE_CHANNEL_INFO) return null
        val idx = data[1].toInt() and 0xFF
        val name = data.copyOfRange(2, 34).toString(Charsets.UTF_8)
            .substringBefore('\u0000').trim()
        val secretHex = data.copyOfRange(34, 50).toHexString()
        return Channel(index = idx, name = name, secretHex = secretHex)
    }

    fun parseBatteryAndStorage(data: ByteArray): BatteryInfo? {
        if (data.size < 3 || (data[0].toInt() and 0xFF) != RESP_CODE_BATT_AND_STORAGE) return null
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val mv = bb.getShort(1).toInt() and 0xFFFF
        val usedKb = if (data.size >= 7) (bb.getInt(3).toLong() and 0xFFFFFFFFL) else 0L
        val totalKb = if (data.size >= 11) (bb.getInt(7).toLong() and 0xFFFFFFFFL) else 0L
        return BatteryInfo(millivolts = mv, usedStorageKb = usedKb, totalStorageKb = totalKb)
    }

    data class MsgSentInfo(val isFlood: Boolean, val expectedAckHex: String, val estTimeoutMs: Long)

    fun parseMsgSent(data: ByteArray): MsgSentInfo? {
        if (data.size < 10 || (data[0].toInt() and 0xFF) != RESP_CODE_SENT) return null
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val isFlood = data[1].toInt() != 0
        val ackHex = data.copyOfRange(2, 6).toHexString()
        val timeout = bb.getInt(6).toLong() and 0xFFFFFFFFL
        return MsgSentInfo(isFlood, ackHex, timeout)
    }

    data class ReceivedContactMsg(
        val pubKeyPrefixHex: String,
        val pathLen: Int,
        val txtType: Int,
        val timestampSec: Long,
        val text: String,
        val snrDb: Float?
    )

    fun parseContactMessage(data: ByteArray): ReceivedContactMsg? {
        val code = data.getOrNull(0)?.toInt()?.and(0xFF) ?: return null
        val isV3 = code == RESP_CODE_CONTACT_MSG_RECV_V3
        if (!isV3 && code != RESP_CODE_CONTACT_MSG_RECV) return null
        var offset = 1
        val snrDb = if (isV3) {
            if (data.size < 20) return null
            val snr = data[offset].toInt() / 4.0f
            offset += 3
            snr
        } else {
            if (data.size < 17) return null
            null
        }
        val prefix = data.copyOfRange(offset, offset + 6).toHexString()
        offset += 6
        val pathLen = data[offset].toInt() and 0xFF
        val txtType = data[offset + 1].toInt() and 0xFF
        offset += 2
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val timestamp = bb.getInt(offset).toLong() and 0xFFFFFFFFL
        offset += 4
        if (txtType == 2 && data.size >= offset + 4) {
            offset += 4 // skip 4-byte signature
        }
        val text = if (offset < data.size) {
            data.copyOfRange(offset, data.size).toString(Charsets.UTF_8).trimEnd('\u0000')
        } else ""
        return ReceivedContactMsg(prefix, pathLen, txtType, timestamp, text, snrDb)
    }

    data class ReceivedChannelMsg(
        val channelIdx: Int,
        val pathLen: Int,
        val txtType: Int,
        val timestampSec: Long,
        val text: String,
        val snrDb: Float?
    )

    fun parseChannelMessage(data: ByteArray): ReceivedChannelMsg? {
        val code = data.getOrNull(0)?.toInt()?.and(0xFF) ?: return null
        val isV3 = code == RESP_CODE_CHANNEL_MSG_RECV_V3
        if (!isV3 && code != RESP_CODE_CHANNEL_MSG_RECV) return null
        var offset = 1
        val snrDb = if (isV3) {
            if (data.size < 11) return null
            val snr = data[offset].toInt() / 4.0f
            offset += 3
            snr
        } else {
            if (data.size < 8) return null
            null
        }
        val channelIdx = data[offset].toInt() and 0xFF
        val pathLen = data[offset + 1].toInt() and 0xFF
        val txtType = data[offset + 2].toInt() and 0xFF
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val timestamp = bb.getInt(offset + 3).toLong() and 0xFFFFFFFFL
        val textStart = offset + 7
        val text = if (textStart < data.size) {
            data.copyOfRange(textStart, data.size).toString(Charsets.UTF_8).trimEnd('\u0000')
        } else ""
        return ReceivedChannelMsg(channelIdx, pathLen, txtType, timestamp, text, snrDb)
    }

    fun parseStats(data: ByteArray): Any? {
        if (data.size < 2 || (data[0].toInt() and 0xFF) != RESP_CODE_STATS) return null
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        return when (data[1].toInt() and 0xFF) {
            STATS_TYPE_CORE -> if (data.size >= 11) CoreStats(
                batteryMv = bb.getShort(2).toInt() and 0xFFFF,
                uptimeSec = bb.getInt(4).toLong() and 0xFFFFFFFFL,
                errFlags = bb.getShort(8).toInt() and 0xFFFF,
                outboundQueueLen = data[10].toInt() and 0xFF
            ) else null

            STATS_TYPE_RADIO -> if (data.size >= 14) RadioStats(
                noiseFloorDbm = bb.getShort(2).toInt(),
                lastRssiDbm = data[4].toInt(),
                lastSnrDb = data[5].toInt() / 4.0f,
                txAirTimeSec = bb.getInt(6).toLong() and 0xFFFFFFFFL,
                rxAirTimeSec = bb.getInt(10).toLong() and 0xFFFFFFFFL
            ) else null

            STATS_TYPE_PACKETS -> if (data.size >= 30) PacketStats(
                packetsRecv = bb.getInt(2).toLong() and 0xFFFFFFFFL,
                packetsSent = bb.getInt(6).toLong() and 0xFFFFFFFFL,
                sentFlood = bb.getInt(10).toLong() and 0xFFFFFFFFL,
                sentDirect = bb.getInt(14).toLong() and 0xFFFFFFFFL,
                recvFlood = bb.getInt(18).toLong() and 0xFFFFFFFFL,
                recvDirect = bb.getInt(22).toLong() and 0xFFFFFFFFL,
                recvErrors = bb.getInt(26).toLong() and 0xFFFFFFFFL
            ) else null

            else -> null
        }
    }

    fun parseLogRxData(data: ByteArray): TrafficPacket? {
        if (data.size < 4 || (data[0].toInt() and 0xFF) != PUSH_CODE_LOG_RX_DATA) return null
        val snrDb = data[1].toInt() / 4.0f
        val rssiDbm = data[2].toInt()
        val raw = data.copyOfRange(3, data.size)
        val header = raw[0].toInt() and 0xFF
        val routeType = header and 0x03
        val payloadType = (header shr 2) and 0x0F
        val pathLen = if (raw.size > 1) (raw[1].toInt() and 0xFF) else 0
        val pathBytes = minOf(pathLen and 0x3F, raw.size - 2).coerceAtLeast(0)
        val pathHex = if (pathBytes > 0) raw.copyOfRange(2, 2 + pathBytes).toHexString() else ""
        return TrafficPacket(
            id = "${System.currentTimeMillis()}-${raw.size}-${rssiDbm}",
            timestampMs = System.currentTimeMillis(),
            rssiDbm = rssiDbm,
            snrDb = snrDb,
            payloadType = payloadType,
            routeType = routeType,
            sizeBytes = raw.size,
            pathHex = pathHex,
            rawHex = raw.toHexString()
        )
    }

    fun parseStatusResponse(data: ByteArray): RepeaterStatus? {
        // [0]=0x87, [1]=0, [2..7]=pubKeyPrefix6, [8..]=status struct
        if (data.size < 36 || (data[0].toInt() and 0xFF) != PUSH_CODE_STATUS_RESPONSE) return null
        val prefix = data.copyOfRange(2, 8).toHexString()
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var off = 8
        fun u16(): Int { val v = bb.getShort(off).toInt() and 0xFFFF; off += 2; return v }
        fun i16(): Int { val v = bb.getShort(off).toInt(); off += 2; return v }
        fun u32(): Long { val v = bb.getInt(off).toLong() and 0xFFFFFFFFL; off += 4; return v }

        val battMv = u16()
        val txQueue = u16()
        val noiseFloor = i16()
        val lastRssi = i16()
        val pktsRecv = u32()
        val pktsSent = u32()
        val totalAir = u32()
        val uptime = u32()
        val sentFlood = if (data.size >= off + 4) u32() else 0L
        val sentDirect = if (data.size >= off + 4) u32() else 0L
        val recvFlood = if (data.size >= off + 4) u32() else 0L
        val recvDirect = if (data.size >= off + 4) u32() else 0L
        val floodDupes = if (data.size >= off + 4) u32() else 0L
        val directDupes = if (data.size >= off + 4) u32() else 0L
        val rxAir = if (data.size >= off + 4) u32() else 0L

        return RepeaterStatus(
            pubKeyPrefix = prefix,
            batteryMv = battMv,
            txQueueLen = txQueue,
            noiseFloorDbm = noiseFloor,
            lastRssiDbm = lastRssi,
            packetsRecv = pktsRecv,
            packetsSent = pktsSent,
            totalAirTimeSec = totalAir,
            uptimeSec = uptime,
            sentFlood = sentFlood,
            sentDirect = sentDirect,
            recvFlood = recvFlood,
            recvDirect = recvDirect,
            floodDupes = floodDupes,
            directDupes = directDupes,
            rxAirTimeSec = rxAir,
            timestampMs = System.currentTimeMillis()
        )
    }

    /**
     * Decodes CayenneLPP telemetry bytes (big-endian) from PUSH_CODE_TELEMETRY_RESPONSE.
     */
    fun parseCayenneLpp(lppBytes: ByteArray): List<TelemetryReading> {
        val readings = mutableListOf<TelemetryReading>()
        val bb = ByteBuffer.wrap(lppBytes).order(ByteOrder.BIG_ENDIAN)
        var i = 0
        while (i + 2 <= lppBytes.size) {
            val ch = lppBytes[i++].toInt() and 0xFF
            val type = lppBytes[i++].toInt() and 0xFF
            when (type) {
                0 -> { // Digital input (1 byte)
                    if (i + 1 > lppBytes.size) break
                    val v = lppBytes[i++].toInt() and 0xFF
                    readings.add(TelemetryReading(ch, "Digital In", "$v", v.toDouble()))
                }
                1 -> { // Digital output (1 byte)
                    if (i + 1 > lppBytes.size) break
                    val v = lppBytes[i++].toInt() and 0xFF
                    readings.add(TelemetryReading(ch, "Digital Out", "$v", v.toDouble()))
                }
                2 -> { // Analog input (2 bytes, 0.01 signed)
                    if (i + 2 > lppBytes.size) break
                    val v = bb.getShort(i) / 100.0; i += 2
                    readings.add(TelemetryReading(ch, "Analog", "%.2f".format(v), v))
                }
                101 -> { // Illuminance (2 bytes, 1 lux)
                    if (i + 2 > lppBytes.size) break
                    val v = bb.getShort(i).toInt() and 0xFFFF; i += 2
                    readings.add(TelemetryReading(ch, "Illuminance", "$v lx", v.toDouble(), "lx"))
                }
                103 -> { // Temperature (2 bytes, 0.1 C signed)
                    if (i + 2 > lppBytes.size) break
                    val v = bb.getShort(i) / 10.0; i += 2
                    readings.add(TelemetryReading(ch, "Temperature", "%.1f °C".format(v), v, "°C"))
                }
                104 -> { // Humidity (1 byte, 0.5 %)
                    if (i + 1 > lppBytes.size) break
                    val v = (lppBytes[i++].toInt() and 0xFF) / 2.0
                    readings.add(TelemetryReading(ch, "Humidity", "%.1f %%".format(v), v, "%"))
                }
                115 -> { // Barometric pressure (2 bytes, 0.1 hPa)
                    if (i + 2 > lppBytes.size) break
                    val v = (bb.getShort(i).toInt() and 0xFFFF) / 10.0; i += 2
                    readings.add(TelemetryReading(ch, "Pressure", "%.1f hPa".format(v), v, "hPa"))
                }
                116 -> { // Voltage (2 bytes, 0.01 V)
                    if (i + 2 > lppBytes.size) break
                    val v = (bb.getShort(i).toInt() and 0xFFFF) / 100.0; i += 2
                    readings.add(TelemetryReading(ch, "Voltage", "%.2f V".format(v), v, "V"))
                }
                117 -> { // Current (2 bytes, 0.001 A)
                    if (i + 2 > lppBytes.size) break
                    val v = (bb.getShort(i).toInt() and 0xFFFF) / 1000.0; i += 2
                    readings.add(TelemetryReading(ch, "Current", "%.3f A".format(v), v, "A"))
                }
                136 -> { // GPS Location (9 bytes: lat 3B, lon 3B, alt 3B)
                    if (i + 9 > lppBytes.size) break
                    val latRaw = ((lppBytes[i].toInt() shl 24) shr 8) or
                        ((lppBytes[i + 1].toInt() and 0xFF) shl 8) or
                        (lppBytes[i + 2].toInt() and 0xFF)
                    val lonRaw = ((lppBytes[i + 3].toInt() shl 24) shr 8) or
                        ((lppBytes[i + 4].toInt() and 0xFF) shl 8) or
                        (lppBytes[i + 5].toInt() and 0xFF)
                    i += 9
                    val lat = latRaw / 10000.0
                    val lon = lonRaw / 10000.0
                    readings.add(TelemetryReading(ch, "GPS", "%.4f, %.4f".format(lat, lon)))
                }
                else -> break
            }
        }
        return readings
    }

    fun parseTraceData(data: ByteArray): TraceResult? {
        if (data.size < 13 || (data[0].toInt() and 0xFF) != PUSH_CODE_TRACE_DATA) return null
        val pathLen = data[2].toInt() and 0xFF
        val flags = data[3].toInt() and 0xFF
        val pathSz = flags and 0x03
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val tag = bb.getInt(4).toLong() and 0xFFFFFFFFL
        val snrCount = pathLen shr pathSz
        if (data.size < 12 + pathLen + snrCount + 1) return null
        val hashes = mutableListOf<String>()
        val step = 1 shl pathSz
        var idx = 12
        while (idx + step <= 12 + pathLen) {
            hashes.add(data.copyOfRange(idx, idx + step).toHexString().uppercase())
            idx += step
        }
        val snrStart = 12 + pathLen
        val snrs = (0 until snrCount).map { data[snrStart + it].toInt() / 4.0f }
        val finalSnr = data[snrStart + snrCount].toInt() / 4.0f
        return TraceResult(tag, hashes, snrs, finalSnr, System.currentTimeMillis())
    }

    // --- Crypto & Geo Utilities ---

    fun deriveHashtagChannelSecret(channelName: String): ByteArray {
        val normalized = if (channelName.startsWith("#")) channelName else "#$channelName"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.copyOf(16)
    }

    fun toMaidenhead(lat: Double, lon: Double): String {
        if (lat == 0.0 && lon == 0.0) return "—"
        val adjLon = lon + 180.0
        val adjLat = lat + 90.0
        val f1 = ('A'.code + (adjLon / 20.0).toInt().coerceIn(0, 17)).toChar()
        val f2 = ('A'.code + (adjLat / 10.0).toInt().coerceIn(0, 17)).toChar()
        val s1 = ('0'.code + ((adjLon % 20.0) / 2.0).toInt().coerceIn(0, 9)).toChar()
        val s2 = ('0'.code + (adjLat % 10.0).toInt().coerceIn(0, 9)).toChar()
        val sub1 = ('a'.code + (((adjLon % 2.0) * 12.0).toInt()).coerceIn(0, 23)).toChar()
        val sub2 = ('a'.code + (((adjLat % 1.0) * 24.0).toInt()).coerceIn(0, 23)).toChar()
        return "$f1$f2$s1$s2$sub1$sub2"
    }

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }

    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun splitMessageIntoChunks(text: String, maxChars: Int = MAX_MSG_CHARS): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val chunks = mutableListOf<String>()
        val estParts = (text.length + maxChars - 10) / (maxChars - 8)
        val bodyLimit = (maxChars - 8).coerceAtLeast(40)
        var start = 0
        while (start < text.length) {
            val end = minOf(start + bodyLimit, text.length)
            chunks.add(text.substring(start, end))
            start = end
        }
        val total = chunks.size
        return chunks.mapIndexed { idx, part -> "[${idx + 1}/$total] $part" }
    }

    /**
     * Computes 1st Fresnel zone radius (meters) at midpoint for LoRa link planning.
     */
    fun fresnelRadiusMeters(distanceMeters: Double, freqMhz: Double): Double {
        if (distanceMeters <= 0.0 || freqMhz <= 0.0) return 0.0
        val lambda = 299.792458 / freqMhz
        val d1 = distanceMeters / 2.0
        return sqrt((lambda * d1 * d1) / distanceMeters)
    }

    /**
     * Computes approximate Sunrise and Sunset local time strings using solar declination.
     */
    fun sunriseSunsetStrings(lat: Double, lon: Double): Pair<String, String> {
        if (lat == 0.0 && lon == 0.0) return "—" to "—"
        val cal = java.util.Calendar.getInstance()
        val dayOfYear = cal.get(java.util.Calendar.DAY_OF_YEAR)
        val tzOffsetHours = cal.timeZone.getOffset(cal.timeInMillis) / 3600000.0
        val decl = Math.toRadians(23.44 * sin(Math.toRadians((360.0 / 365.0) * (dayOfYear - 81))))
        val latRad = Math.toRadians(lat.coerceIn(-66.0, 66.0))
        val cosH = (-tan(latRad) * tan(decl)).coerceIn(-0.99, 0.99)
        val hourAngleDeg = Math.toDegrees(acos(cosH))
        val solarNoonHours = 12.0 + tzOffsetHours - (lon / 15.0)
        val sunriseH = (solarNoonHours - hourAngleDeg / 15.0 + 24.0) % 24.0
        val sunsetH = (solarNoonHours + hourAngleDeg / 15.0 + 24.0) % 24.0
        fun fmt(h: Double): String {
            val totalMin = (h * 60).roundToInt()
            val hh = (totalMin / 60) % 24
            val mm = totalMin % 60
            return "%02d:%02d".format(hh, mm)
        }
        return fmt(sunriseH) to fmt(sunsetH)
    }
}

fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }

fun String.hexToByteArray(): ByteArray {
    val clean = replace(" ", "").replace(":", "")
    require(clean.length % 2 == 0) { "Hex string must have even length" }
    return ByteArray(clean.length / 2) { i ->
        clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}
