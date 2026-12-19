package com.waymark.meshcore

import com.waymark.meshcore.protocol.MeshCoreProtocol
import com.waymark.meshcore.protocol.hexToByteArray
import com.waymark.meshcore.protocol.toHexString
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MeshCoreProtocolTest {

    @Test
    fun deriveHashtagChannelSecret_matchesMeshCoreSpec() {
        // companion_protocol.md: sha256("#test")[0..16] == 9cd8fcf22a47333b591d96a2b848b73f
        val secret = MeshCoreProtocol.deriveHashtagChannelSecret("#test")
        assertEquals("9cd8fcf22a47333b591d96a2b848b73f", secret.toHexString())
        val secretWithoutHash = MeshCoreProtocol.deriveHashtagChannelSecret("test")
        assertEquals("9cd8fcf22a47333b591d96a2b848b73f", secretWithoutHash.toHexString())
    }

    @Test
    fun serialFrameDecoder_handlesSplitAndCombinedFrames() {
        val payload1 = byteArrayOf(0x00, 0x01, 0x02)
        val payload2 = byteArrayOf(0x05, 0x10, 0x20, 0x30)

        // Verify outbound encoding uses '>'
        val outbound = MeshCoreProtocol.encodeSerialFrame(payload1)
        assertEquals('>'.code.toByte(), outbound[0])

        // Inbound frames from firmware use '<'
        fun inboundFrame(p: ByteArray): ByteArray =
            byteArrayOf('<'.code.toByte(), (p.size and 0xFF).toByte(), ((p.size shr 8) and 0xFF).toByte()) + p

        val combined = inboundFrame(payload1) + inboundFrame(payload2)

        val decoder = MeshCoreProtocol.SerialFrameDecoder()
        val part1 = decoder.feed(combined.copyOfRange(0, 4))
        assertTrue(part1.isEmpty())

        val part2 = decoder.feed(combined.copyOfRange(4, combined.size))
        assertEquals(2, part2.size)
        assertArrayEquals(payload1, part2[0])
        assertArrayEquals(payload2, part2[1])
    }

    @Test
    fun parseSelfInfo_parsesAllFields() {
        val nameBytes = "Wio L2 Pro".toByteArray(Charsets.UTF_8)
        val frame = ByteBuffer.allocate(58 + nameBytes.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(MeshCoreProtocol.RESP_CODE_SELF_INFO.toByte())
            put(1.toByte()) // advType
            put(22.toByte()) // txPower
            put(22.toByte()) // maxTxPower
            put(ByteArray(32) { 0xAA.toByte() })
            putInt((47.6062 * 1e6).toInt())
            putInt((-122.3321 * 1e6).toInt())
            put(1.toByte()) // multiAcks
            put(1.toByte()) // advLocPolicy
            put(0x15.toByte()) // telemetry
            put(1.toByte()) // manualAdd
            putInt(910525) // 910.525 MHz
            putInt(62500) // 62.5 kHz
            put(7.toByte()) // SF7
            put(5.toByte()) // CR5
            put(nameBytes)
        }.array()

        val info = MeshCoreProtocol.parseSelfInfo(frame)
        assertNotNull(info)
        assertEquals("Wio L2 Pro", info!!.name)
        assertEquals(22, info.txPower)
        assertEquals(910.525, info.radioFreqMhz, 0.001)
        assertEquals(62.5, info.radioBwKhz, 0.01)
        assertEquals(7, info.radioSf)
        assertEquals(5, info.radioCr)
        assertTrue(info.manualAddContacts)
        assertEquals(47.6062, info.advLat, 0.0001)
        assertEquals(-122.3321, info.advLon, 0.0001)
    }

    @Test
    fun parseChannelMessageV3_parsesSnrAndText() {
        val text = "Alice: Hello Mesh"
        val tb = text.toByteArray(Charsets.UTF_8)
        val frame = ByteBuffer.allocate(11 + tb.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(MeshCoreProtocol.RESP_CODE_CHANNEL_MSG_RECV_V3.toByte())
            put((7.5f * 4).toInt().toByte())
            putShort(0)
            put(1.toByte())
            put(0xFF.toByte())
            put(0.toByte())
            putInt(1700000000)
            put(tb)
        }.array()

        val parsed = MeshCoreProtocol.parseChannelMessage(frame)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.channelIdx)
        assertEquals(7.5f, parsed.snrDb!!, 0.01f)
        assertEquals(text, parsed.text)
    }

    @Test
    fun parseCayenneLpp_decodesTempHumidityVoltage() {
        val lpp = byteArrayOf(
            0x01, 103, 0x00, 0xD6.toByte(), // 21.4 C
            0x02, 104, 0x74,               // 58.0 %
            0x03, 116, 0x01, 0x9C.toByte() // 4.12 V
        )
        val readings = MeshCoreProtocol.parseCayenneLpp(lpp)
        assertEquals(3, readings.size)
        assertEquals("Temperature", readings[0].typeName)
        assertEquals(21.4, readings[0].numericValue!!, 0.01)
        assertEquals("Humidity", readings[1].typeName)
        assertEquals(58.0, readings[1].numericValue!!, 0.01)
        assertEquals("Voltage", readings[2].typeName)
        assertEquals(4.12, readings[2].numericValue!!, 0.01)
    }

    @Test
    fun splitMessageIntoChunks_respectsMaxChars() {
        val longText = "A".repeat(260)
        val chunks = MeshCoreProtocol.splitMessageIntoChunks(longText, 133)
        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.length <= 133 })
        assertTrue(chunks.first().startsWith("[1/"))
    }

    @Test
    fun maidenheadAndDistance_areAccurate() {
        val grid = MeshCoreProtocol.toMaidenhead(47.6062, -122.3321)
        assertEquals("CN87uo", grid)
        val dist = MeshCoreProtocol.distanceMeters(47.6062, -122.3321, 47.6062, -122.3321)
        assertEquals(0.0, dist, 0.01)
    }
}
