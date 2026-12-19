package com.waymark.meshcore.transport

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.*
import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.DiscoveredDevice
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

/**
 * Native Android USB Host serial transport for MeshCore / Waymark `-usb` builds
 * (ESP32-S3 CDC-ACM, CP210x, CH340, FTDI, nRF52840).
 */
class UsbSerialTransport(
    private val context: Context,
    private val deviceId: Int? = null
) : MeshTransport {

    override val type = TransportType.USB_SERIAL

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

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    private var connection: UsbDeviceConnection? = null
    private var usbInterface: UsbInterface? = null
    private var epIn: UsbEndpoint? = null
    private var epOut: UsbEndpoint? = null
    private var readJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val frameDecoder = MeshCoreProtocol.SerialFrameDecoder()

    companion object {
        const val ACTION_USB_PERMISSION = "com.waymark.meshcore.USB_PERMISSION"

        fun listDevices(context: Context): List<DiscoveredDevice> {
            val mgr = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return emptyList()
            return mgr.deviceList.values.map { dev ->
                DiscoveredDevice(
                    name = dev.productName ?: "USB Serial (${"%04X:%04X".format(dev.vendorId, dev.productId)})",
                    address = dev.deviceId.toString(),
                    rssi = 0,
                    transportType = TransportType.USB_SERIAL
                )
            }
        }
    }

    override suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        val mgr = usbManager ?: run {
            _statusMessage.value = "USB Host not supported"
            return@withContext false
        }
        val device = if (deviceId != null) {
            mgr.deviceList.values.firstOrNull { it.deviceId == deviceId }
        } else {
            mgr.deviceList.values.firstOrNull()
        }
        if (device == null) {
            _statusMessage.value = "No USB serial radio connected"
            return@withContext false
        }

        if (!mgr.hasPermission(device)) {
            val pi = PendingIntent.getBroadcast(
                context, 0, Intent(ACTION_USB_PERMISSION),
                PendingIntent.FLAG_IMMUTABLE
            )
            mgr.requestPermission(device, pi)
            _statusMessage.value = "Approve USB permission prompt and retry"
            return@withContext false
        }

        _connectionState.value = ConnectionState.CONNECTING
        val conn = mgr.openDevice(device) ?: run {
            _statusMessage.value = "Failed to open USB device"
            _connectionState.value = ConnectionState.DISCONNECTED
            return@withContext false
        }

        // Locate bulk IN/OUT endpoints (CDC Data interface or vendor serial interface)
        var targetIf: UsbInterface? = null
        var inEp: UsbEndpoint? = null
        var outEp: UsbEndpoint? = null
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            var foundIn: UsbEndpoint? = null
            var foundOut: UsbEndpoint? = null
            for (e in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(e)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) foundIn = ep
                    else if (ep.direction == UsbConstants.USB_DIR_OUT) foundOut = ep
                }
            }
            if (foundIn != null && foundOut != null) {
                targetIf = intf
                inEp = foundIn
                outEp = foundOut
                break
            }
        }

        if (targetIf == null || inEp == null || outEp == null) {
            conn.close()
            _statusMessage.value = "No USB bulk serial endpoints found"
            _connectionState.value = ConnectionState.DISCONNECTED
            return@withContext false
        }

        if (!conn.claimInterface(targetIf, true)) {
            conn.close()
            _statusMessage.value = "Could not claim USB interface"
            _connectionState.value = ConnectionState.DISCONNECTED
            return@withContext false
        }

        // Set CDC-ACM 115200 8N1 & DTR/RTS (safe no-op if device ignores CDC control)
        val lineCoding = byteArrayOf(
            0x00, 0xC2.toByte(), 0x01, 0x00, // 115200 LE
            0x00, // 1 stop bit
            0x00, // no parity
            0x08  // 8 data bits
        )
        conn.controlTransfer(0x21, 0x20, 0, 0, lineCoding, lineCoding.size, 500)
        conn.controlTransfer(0x21, 0x22, 0x03, 0, null, 0, 500) // DTR+RTS

        connection = conn
        usbInterface = targetIf
        epIn = inEp
        epOut = outEp
        frameDecoder.reset()

        _connectionState.value = ConnectionState.CONNECTED
        _statusMessage.value = "USB connected (${device.productName ?: "Serial"})"
        startReader(conn, inEp)
        true
    }

    private fun startReader(conn: UsbDeviceConnection, inEp: UsbEndpoint) {
        readJob?.cancel()
        readJob = scope.launch {
            val buf = ByteArray(inEp.maxPacketSize.coerceAtLeast(64))
            while (isActive) {
                val n = conn.bulkTransfer(inEp, buf, buf.size, 250)
                if (n > 0) {
                    val frames = frameDecoder.feed(buf.copyOfRange(0, n))
                    for (f in frames) {
                        _incomingFrames.tryEmit(f)
                    }
                }
            }
        }
    }

    override suspend fun sendFrame(frame: ByteArray): Boolean = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            val conn = connection ?: return@withContext false
            val out = epOut ?: return@withContext false
            val encoded = MeshCoreProtocol.encodeSerialFrame(frame)
            val sent = conn.bulkTransfer(out, encoded, encoded.size, 2000)
            sent == encoded.size
        }
    }

    override suspend fun disconnect() {
        readJob?.cancel()
        withContext(Dispatchers.IO) {
            try {
                usbInterface?.let { connection?.releaseInterface(it) }
                connection?.close()
            } catch (_: Exception) {
            }
        }
        connection = null
        usbInterface = null
        epIn = null
        epOut = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }
}
