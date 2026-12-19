package com.waymark.meshcore.meshtastic

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Lightweight MQTT v3.1.1 TCP client for Meshtastic Client Proxy bridging.
 */
class MeshtasticMqttClient(
    private val onMessage: (topic: String, payload: ByteArray, retained: Boolean) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: Socket? = null
    private var out: OutputStream? = null
    private var readJob: Job? = null
    private var pingJob: Job? = null

    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()

    private val _status = MutableStateFlow("MQTT disconnected")
    val status = _status.asStateFlow()

    fun connect(
        host: String,
        port: Int = 1883,
        username: String = "",
        password: String = "",
        subscribeTopic: String = "msh/US/#"
    ) {
        disconnect()
        scope.launch {
            try {
                _status.value = "Connecting MQTT $host:$port..."
                val s = Socket()
                s.connect(InetSocketAddress(host, port), 8000)
                socket = s
                val o = s.getOutputStream()
                val i = s.getInputStream()
                out = o

                // CONNECT packet
                val clientId = "waymark-${System.currentTimeMillis() % 100000}"
                o.write(buildConnectPacket(clientId, username, password))
                o.flush()

                // Wait for CONNACK (0x20 0x02 0x00 0x00)
                val connAck = ByteArray(4)
                if (i.read(connAck) < 4 || connAck[0] != 0x20.toByte() || connAck[3] != 0x00.toByte()) {
                    _status.value = "MQTT auth/connect rejected"
                    disconnect()
                    return@launch
                }

                // SUBSCRIBE
                o.write(buildSubscribePacket(1, subscribeTopic))
                o.flush()

                _connected.value = true
                _status.value = "MQTT connected ($host)"
                startPingLoop(o)
                startReader(i)
            } catch (e: Exception) {
                _status.value = "MQTT error: ${e.message}"
                disconnect()
            }
        }
    }

    fun publish(topic: String, payload: ByteArray, retained: Boolean = false) {
        val o = out ?: return
        scope.launch {
            try {
                val varHdr = ByteArrayOutputStream().apply {
                    writeUtf8(topic)
                }.toByteArray()
                val flags = if (retained) 0x31 else 0x30
                val remLen = varHdr.size + payload.size
                val pkt = ByteArrayOutputStream().apply {
                    write(flags)
                    writeVarLen(remLen)
                    write(varHdr)
                    write(payload)
                }.toByteArray()
                synchronized(o) {
                    o.write(pkt)
                    o.flush()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun startPingLoop(o: OutputStream) {
        pingJob = scope.launch {
            while (isActive) {
                delay(30_000L)
                try {
                    synchronized(o) {
                        o.write(byteArrayOf(0xC0.toByte(), 0x00))
                        o.flush()
                    }
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private fun startReader(input: InputStream) {
        readJob = scope.launch {
            try {
                while (isActive) {
                    val hdr = input.read()
                    if (hdr < 0) break
                    val remLen = readVarLen(input)
                    if (remLen < 0) break
                    val body = ByteArray(remLen)
                    var read = 0
                    while (read < remLen) {
                        val n = input.read(body, read, remLen - read)
                        if (n <= 0) break
                        read += n
                    }
                    if (read < remLen) break
                    val pktType = (hdr ushr 4) and 0x0F
                    if (pktType == 3 && body.size >= 2) { // PUBLISH
                        val topicLen = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                        if (2 + topicLen <= body.size) {
                            val topic = body.copyOfRange(2, 2 + topicLen).toString(Charsets.UTF_8)
                            val qos = (hdr ushr 1) and 0x03
                            val payloadStart = 2 + topicLen + if (qos > 0) 2 else 0
                            val payload = if (payloadStart <= body.size) body.copyOfRange(payloadStart, body.size) else ByteArray(0)
                            val retained = (hdr and 0x01) != 0
                            onMessage(topic, payload, retained)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                _connected.value = false
                _status.value = "MQTT disconnected"
            }
        }
    }

    fun disconnect() {
        pingJob?.cancel()
        readJob?.cancel()
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        out = null
        _connected.value = false
        _status.value = "MQTT disconnected"
    }

    private fun buildConnectPacket(clientId: String, user: String, pass: String): ByteArray {
        val varHdr = byteArrayOf(0x00, 0x04, 'M'.code.toByte(), 'Q'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 0x04)
        var flags = 0x02 // Clean session
        if (user.isNotEmpty()) flags = flags or 0x80
        if (pass.isNotEmpty()) flags = flags or 0x40
        val payload = ByteArrayOutputStream().apply {
            writeUtf8(clientId)
            if (user.isNotEmpty()) writeUtf8(user)
            if (pass.isNotEmpty()) writeUtf8(pass)
        }.toByteArray()
        val remLen = varHdr.size + 3 + payload.size
        return ByteArrayOutputStream().apply {
            write(0x10)
            writeVarLen(remLen)
            write(varHdr)
            write(flags)
            write(0x00); write(60) // keepalive 60s
            write(payload)
        }.toByteArray()
    }

    private fun buildSubscribePacket(msgId: Int, topic: String): ByteArray {
        val body = ByteArrayOutputStream().apply {
            write((msgId ushr 8) and 0xFF); write(msgId and 0xFF)
            writeUtf8(topic)
            write(0x00) // QoS 0
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write(0x82)
            writeVarLen(body.size)
            write(body)
        }.toByteArray()
    }

    private fun ByteArrayOutputStream.writeUtf8(s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        write((b.size ushr 8) and 0xFF)
        write(b.size and 0xFF)
        write(b)
    }

    private fun ByteArrayOutputStream.writeVarLen(len: Int) {
        var x = len
        do {
            var digit = x % 128
            x /= 128
            if (x > 0) digit = digit or 0x80
            write(digit)
        } while (x > 0)
    }

    private fun readVarLen(input: InputStream): Int {
        var mult = 1
        var value = 0
        while (true) {
            val b = input.read()
            if (b < 0) return -1
            value += (b and 0x7F) * mult
            if ((b and 0x80) == 0) return value
            mult *= 128
        }
    }
}
