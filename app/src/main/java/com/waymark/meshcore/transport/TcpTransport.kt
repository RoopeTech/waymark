package com.waymark.meshcore.transport

import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.TransportType
import com.waymark.meshcore.protocol.MeshCoreProtocol
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

class TcpTransport(
    private val host: String,
    private val port: Int = 5000
) : MeshTransport {

    override val type = TransportType.WIFI_TCP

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

    private var socket: Socket? = null
    private var outputStream: OutputStream? = null
    private var readJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val frameDecoder = MeshCoreProtocol.SerialFrameDecoder()

    override suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        _connectionState.value = ConnectionState.CONNECTING
        _statusMessage.value = "Connecting to $host:$port..."
        try {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), 6_000)
            s.tcpNoDelay = true
            socket = s
            outputStream = s.getOutputStream()
            val input = s.getInputStream()
            frameDecoder.reset()
            _connectionState.value = ConnectionState.CONNECTED
            _statusMessage.value = "Wi-Fi TCP connected ($host:$port)"
            startReader(input)
            true
        } catch (e: Exception) {
            _statusMessage.value = "TCP error: ${e.message}"
            _connectionState.value = ConnectionState.DISCONNECTED
            false
        }
    }

    private fun startReader(input: InputStream) {
        readJob?.cancel()
        readJob = scope.launch {
            val buf = ByteArray(2048)
            try {
                while (isActive) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n > 0) {
                        val frames = frameDecoder.feed(buf.copyOfRange(0, n))
                        for (f in frames) {
                            _incomingFrames.tryEmit(f)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                _connectionState.value = ConnectionState.DISCONNECTED
                _statusMessage.value = "TCP connection closed"
            }
        }
    }

    override suspend fun sendFrame(frame: ByteArray): Boolean = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            try {
                val out = outputStream ?: return@withContext false
                val encoded = MeshCoreProtocol.encodeSerialFrame(frame)
                out.write(encoded)
                out.flush()
                true
            } catch (e: Exception) {
                _statusMessage.value = "TCP write failed: ${e.message}"
                false
            }
        }
    }

    override suspend fun disconnect() {
        readJob?.cancel()
        withContext(Dispatchers.IO) {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
        socket = null
        outputStream = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }
}
