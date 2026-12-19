package com.waymark.meshcore.model

import kotlinx.serialization.Serializable

enum class TransportType {
    BLE,
    WIFI_TCP,
    USB_SERIAL,
    SIMULATED
}

enum class ConnectionState {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    SYNCING,
    CONNECTED
}

enum class NodeType(val code: Int, val label: String) {
    NONE(0, "Unknown"),
    CHAT(1, "Companion"),
    REPEATER(2, "Repeater"),
    ROOM(3, "Room Server"),
    SENSOR(4, "Sensor");

    companion object {
        fun fromCode(code: Int): NodeType = entries.firstOrNull { it.code == code } ?: NONE
    }
}

enum class MessageStatus {
    SENDING,
    SENT,
    DELIVERED,
    FAILED
}

enum class WaymarkThemeMode(val label: String) {
    DARK("Dark"),
    NEON("Neon"),
    LIGHT("Light"),
    SUNLIGHT("Sunlight"),
    NIGHT("Night"),
    OCEAN("Ocean"),
    CARTOON("Cartoon"),
    RED_RADAR("Red Radar"),
    GREEN_RADAR("Green Radar")
}

@Serializable
data class Contact(
    val publicKeyHex: String,
    val name: String,
    val type: Int = NodeType.CHAT.code,
    val flags: Int = 0,
    val outPathLen: Int = 0xFF, // 0xFF = flood / unknown
    val outPathHex: String = "",
    val lastAdvertTimestamp: Long = 0L,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val lastMod: Long = 0L,
    val isFavorite: Boolean = false,
    val isBlocked: Boolean = false,
    val lastRssi: Int? = null,
    val lastSnr: Float? = null
) {
    val shortId: String
        get() = publicKeyHex.take(12).uppercase()

    val nodeType: NodeType
        get() = NodeType.fromCode(type)

    val isFloodPath: Boolean
        get() = outPathLen == 0xFF || outPathLen == -1

    val hopCount: Int
        get() = if (isFloodPath) -1 else (outPathLen and 0x3F)

    val hasValidLocation: Boolean
        get() = latitude != 0.0 || longitude != 0.0
}

@Serializable
data class Channel(
    val index: Int,
    val name: String,
    val secretHex: String,
    val isMuted: Boolean = false
) {
    val isEmpty: Boolean
        get() = name.isBlank() && secretHex.all { it == '0' }

    val isPublic: Boolean
        get() = secretHex.equals(PUBLIC_CHANNEL_SECRET_HEX, ignoreCase = true)

    val isHashtag: Boolean
        get() = name.startsWith("#") && !isPublic

    companion object {
        const val PUBLIC_CHANNEL_SECRET_HEX = "8b3387e9c5cdea6ac9e5edbaa115cd72"
    }
}

@Serializable
data class MeshMessage(
    val id: String,
    val conversationId: String, // "ch:0" or "dm:<12-char-prefix>"
    val senderName: String,
    val senderKeyPrefix: String? = null,
    val text: String,
    val timestampSec: Long,
    val isOutgoing: Boolean,
    val status: MessageStatus = MessageStatus.SENT,
    val snrDb: Float? = null,
    val pathLen: Int = 0xFF,
    val pathHops: List<String> = emptyList(),
    val expectedAckHex: String? = null,
    val roundTripMs: Long? = null,
    val txtType: Int = 0,
    val reactions: Map<String, Int> = emptyMap(),
    val replyToText: String? = null
) {
    val isFlood: Boolean
        get() = pathLen == 0xFF || pathLen == -1
}

@Serializable
data class SelfInfo(
    val advType: Int = 1,
    val txPower: Int = 22,
    val maxTxPower: Int = 22,
    val publicKeyHex: String = "",
    val advLat: Double = 0.0,
    val advLon: Double = 0.0,
    val multiAcks: Int = 0,
    val advLocPolicy: Int = 0,
    val telemetryModeEnv: Int = 0,
    val telemetryModeLoc: Int = 0,
    val telemetryModeBase: Int = 0,
    val manualAddContacts: Boolean = false,
    val radioFreqMhz: Double = 910.525,
    val radioBwKhz: Double = 62.5,
    val radioSf: Int = 7,
    val radioCr: Int = 5,
    val name: String = "Waymark Node"
) {
    val shortId: String
        get() = publicKeyHex.take(12).uppercase()
}

@Serializable
data class DeviceInfo(
    val fwVer: Int = 0,
    val maxContacts: Int = 100,
    val maxChannels: Int = 8,
    val blePin: Long = 0L,
    val fwBuild: String = "",
    val model: String = "",
    val version: String = "",
    val clientRepeat: Boolean = false,
    val pathHashMode: Int = 0
)

@Serializable
data class BatteryInfo(
    val millivolts: Int = 0,
    val usedStorageKb: Long = 0L,
    val totalStorageKb: Long = 0L
) {
    val percentage: Int
        get() = ((millivolts - 3200).coerceIn(0, 1000) / 10)
}

@Serializable
data class CoreStats(
    val batteryMv: Int = 0,
    val uptimeSec: Long = 0L,
    val errFlags: Int = 0,
    val outboundQueueLen: Int = 0
)

@Serializable
data class RadioStats(
    val noiseFloorDbm: Int = -118,
    val lastRssiDbm: Int = -95,
    val lastSnrDb: Float = 8.5f,
    val txAirTimeSec: Long = 0L,
    val rxAirTimeSec: Long = 0L
)

@Serializable
data class PacketStats(
    val packetsRecv: Long = 0L,
    val packetsSent: Long = 0L,
    val sentFlood: Long = 0L,
    val sentDirect: Long = 0L,
    val recvFlood: Long = 0L,
    val recvDirect: Long = 0L,
    val recvErrors: Long = 0L
)

@Serializable
data class SpectrumSample(
    val timestampMs: Long,
    val noiseFloorDbm: Int,
    val rssiDbm: Int,
    val snrDb: Float
)

@Serializable
data class TrafficPacket(
    val id: String,
    val timestampMs: Long,
    val rssiDbm: Int,
    val snrDb: Float,
    val payloadType: Int,
    val routeType: Int,
    val sizeBytes: Int,
    val senderName: String? = null,
    val senderKeyPrefix: String? = null,
    val pathHex: String = "",
    val rawHex: String = ""
) {
    val marginDb: Int
        get() = rssiDbm - (-118)
}

@Serializable
data class TelemetryReading(
    val channel: Int,
    val typeName: String,
    val valueDisplay: String,
    val numericValue: Double? = null,
    val unit: String = ""
)

@Serializable
data class RepeaterStatus(
    val pubKeyPrefix: String,
    val batteryMv: Int,
    val txQueueLen: Int,
    val noiseFloorDbm: Int,
    val lastRssiDbm: Int,
    val packetsRecv: Long,
    val packetsSent: Long,
    val totalAirTimeSec: Long,
    val uptimeSec: Long,
    val sentFlood: Long,
    val sentDirect: Long,
    val recvFlood: Long,
    val recvDirect: Long,
    val floodDupes: Long,
    val directDupes: Long,
    val rxAirTimeSec: Long,
    val timestampMs: Long
)

@Serializable
data class TraceResult(
    val tag: Long,
    val pathHashes: List<String>,
    val pathSnrsDb: List<Float>,
    val finalSnrDb: Float,
    val timestampMs: Long
)

data class DiscoveredDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val transportType: TransportType
)

@Serializable
data class TripPoint(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double = 0.0,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class TripRecord(
    val id: String,
    val name: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val points: List<TripPoint>
) {
    val distanceMeters: Double
        get() {
            var total = 0.0
            for (i in 1 until points.size) {
                total += com.waymark.meshcore.protocol.MeshCoreProtocol.distanceMeters(
                    points[i - 1].lat, points[i - 1].lon,
                    points[i].lat, points[i].lon
                )
            }
            return total
        }

    val climbMeters: Double
        get() {
            var climb = 0.0
            for (i in 1 until points.size) {
                val d = points[i].altitudeM - points[i - 1].altitudeM
                if (d > 0) climb += d
            }
            return climb
        }
}

@Serializable
data class RangeTestSample(
    val index: Int,
    val timestampMs: Long,
    val lat: Double,
    val lon: Double,
    val rssiDbm: Int,
    val snrDb: Float
)

@Serializable
data class AppPreferences(
    val themeMode: WaymarkThemeMode = WaymarkThemeMode.DARK,
    val useImperialUnits: Boolean = true,
    val use24HourClock: Boolean = false,
    val lastTransportType: TransportType? = null,
    val lastBleAddress: String? = null,
    val lastBleName: String? = null,
    val lastTcpHost: String = "192.168.4.1",
    val lastTcpPort: Int = 5000,
    val tcpHosts: List<String> = listOf("192.168.4.1"),
    val updateRepo: String = "RoopeTech/waymark",
    val autoReconnect: Boolean = true,
    val quickReplies: List<String> = listOf(
        "Copy that 👍",
        "On my way",
        "All clear here",
        "Signal check?",
        "Standing by"
    )
)
