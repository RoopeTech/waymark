package com.waymark.meshcore

import com.waymark.meshcore.meshtastic.MeshtasticProto
import com.waymark.meshcore.meshtastic.ProtoWire
import org.junit.Assert.*
import org.junit.Test

class MeshtasticProtocolTest {

    @Test
    fun streamFrameDecoder_handlesSplitFrames() {
        val payload = MeshtasticProto.buildWantConfig(999L)
        val encoded = MeshtasticProto.encodeStreamFrame(payload)
        assertEquals(0x94.toByte(), encoded[0])
        assertEquals(0xC3.toByte(), encoded[1])

        val decoder = MeshtasticProto.StreamFrameDecoder()
        assertTrue(decoder.feed(encoded.copyOfRange(0, 3)).isEmpty())
        val out = decoder.feed(encoded.copyOfRange(3, encoded.size))
        assertEquals(1, out.size)
        assertArrayEquals(payload, out[0])
    }

    @Test
    fun buildAndDecodeTextMessage_roundTrips() {
        val toRadio = MeshtasticProto.buildTextMessage("Hello Meshtastic", channelIndex = 0, packetId = 42)
        val fields = ProtoWire.readFields(toRadio)
        val packetField = fields.firstOrNull { it.number == 1 }
        assertNotNull(packetField)

        // Wrap MeshPacket bytes into FromRadio.packet (field 2)
        val fromRadio = ProtoWire.Writer().apply {
            writeBytes(2, packetField!!.bytes)
        }.toByteArray()

        val events = MeshtasticProto.decodeFromRadio(fromRadio)
        assertEquals(1, events.size)
        val msgEvent = events[0] as MeshtasticProto.FromRadioEvent.TextMsg
        assertEquals("Hello Meshtastic", msgEvent.message.text)
        assertEquals(42L, msgEvent.message.id)
    }
}
