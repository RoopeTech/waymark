package com.waymark.meshcore.meshtastic

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.DiscoveredDevice
import com.waymark.meshcore.model.TransportType
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

interface MeshtasticTransport {
    val type: TransportType
    val connectionState: StateFlow<ConnectionState>
    val incomingPackets: Flow<ByteArray>
    val statusMessage: StateFlow<String?>

    suspend fun connect(): Boolean
    suspend fun sendToRadio(protoBytes: ByteArray): Boolean
    suspend fun disconnect()
}

@SuppressLint("MissingPermission")
class MeshtasticBleScanner(private val context: Context) {
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _devices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val devices = _devices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning = _isScanning.asStateFlow()

    private val foundMap = ConcurrentHashMap<String, DiscoveredDevice>()
    private var scanCallback: ScanCallback? = null

    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        if (_isScanning.value) return
        foundMap.clear()
        _devices.value = emptyList()
        _isScanning.value = true

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val rawName = result.scanRecord?.deviceName ?: dev.name
                val hasMesh = result.scanRecord?.serviceUuids?.any {
                    it.uuid == MeshtasticProto.BLE_SERVICE_UUID
                } == true
                if (hasMesh || (rawName != null && (
                        rawName.contains("Meshtastic", ignoreCase = true) ||
                        rawName.contains("Mesh", ignoreCase = true)
                    ))
                ) {
                    val displayName = rawName ?: "Meshtastic (${dev.address.takeLast(5)})"
                    foundMap[dev.address] = DiscoveredDevice(displayName, dev.address, result.rssi, TransportType.BLE)
                    _devices.value = foundMap.values.sortedByDescending { it.rssi }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                _isScanning.value = false
            }
        }
        scanCallback = callback
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
    }

    fun stopScan() {
        val cb = scanCallback ?: return
        try {
            adapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (_: Exception) {
        }
        scanCallback = null
        _isScanning.value = false
    }
}

@SuppressLint("MissingPermission")
class MeshtasticBleTransport(
    private val context: Context,
    private val address: String
) : MeshtasticTransport {

    override val type = TransportType.BLE

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState = _connectionState.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val incomingPackets = _incomingPackets.asSharedFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    override val statusMessage = _statusMessage.asStateFlow()

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private var gatt: BluetoothGatt? = null
    private var toRadioChar: BluetoothGattCharacteristic? = null
    private var fromRadioChar: BluetoothGattCharacteristic? = null
    private var fromNumChar: BluetoothGattCharacteristic? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private var readyDeferred: CompletableDeferred<Boolean>? = null
    private var writeDeferred: CompletableDeferred<Boolean>? = null
    private var readDeferred: CompletableDeferred<ByteArray?>? = null
    private var drainJob: Job? = null

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                gatt.requestMtu(512)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                _connectionState.value = ConnectionState.DISCONNECTED
                _statusMessage.value = "Meshtastic BLE disconnected"
                readyDeferred?.complete(false)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            gatt.discoverServices()
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val svc = gatt.getService(MeshtasticProto.BLE_SERVICE_UUID)
            toRadioChar = svc?.getCharacteristic(MeshtasticProto.BLE_TORADIO_UUID)
            fromRadioChar = svc?.getCharacteristic(MeshtasticProto.BLE_FROMRADIO_UUID)
            fromNumChar = svc?.getCharacteristic(MeshtasticProto.BLE_FROMNUM_UUID)
            if (toRadioChar == null || fromRadioChar == null) {
                _statusMessage.value = "Meshtastic BLE service not found"
                readyDeferred?.complete(false)
                return
            }
            val fn = fromNumChar
            if (fn != null) {
                gatt.setCharacteristicNotification(fn, true)
                val desc = fn.getDescriptor(MeshtasticProto.CCCD_UUID)
                if (desc != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(desc)
                    }
                    return
                }
            }
            _connectionState.value = ConnectionState.CONNECTED
            readyDeferred?.complete(true)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            _connectionState.value = ConnectionState.CONNECTED
            _statusMessage.value = "Meshtastic BLE connected"
            readyDeferred?.complete(true)
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            writeDeferred?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                readDeferred?.complete(if (status == BluetoothGatt.GATT_SUCCESS) characteristic.value else null)
            }
        }

        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            readDeferred?.complete(if (status == BluetoothGatt.GATT_SUCCESS) value else null)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            triggerDrain()
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            triggerDrain()
        }
    }

    private fun triggerDrain() {
        if (drainJob?.isActive == true) return
        drainJob = scope.launch {
            while (isActive) {
                val data = readFromRadioOnce()
                if (data == null || data.isEmpty()) break
                _incomingPackets.tryEmit(data)
            }
        }
    }

    private suspend fun readFromRadioOnce(): ByteArray? = ioMutex.withLock {
        val g = gatt ?: return null
        val fr = fromRadioChar ?: return null
        val def = CompletableDeferred<ByteArray?>()
        readDeferred = def
        if (!g.readCharacteristic(fr)) {
            readDeferred = null
            return null
        }
        val res = withTimeoutOrNull(3000L) { def.await() }
        readDeferred = null
        return res
    }

    override suspend fun connect(): Boolean {
        val adapter = bluetoothManager?.adapter ?: return false
        val device = try { adapter.getRemoteDevice(address) } catch (_: Exception) { return false }
        _connectionState.value = ConnectionState.CONNECTING
        repeat(3) { attempt ->
            _statusMessage.value = if (attempt == 0) "Connecting Meshtastic BLE..." else "Retrying Meshtastic BLE (${attempt + 1}/3)..."
            val def = CompletableDeferred<Boolean>()
            readyDeferred = def
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            val ok = withTimeoutOrNull(12_000L) { def.await() } ?: false
            if (ok) return true
            try {
                gatt?.disconnect()
                gatt?.close()
            } catch (_: Exception) {
            }
            gatt = null
            if (attempt < 2) delay(1500L)
        }
        _connectionState.value = ConnectionState.DISCONNECTED
        return false
    }

    override suspend fun sendToRadio(protoBytes: ByteArray): Boolean {
        val ok = ioMutex.withLock {
            val g = gatt ?: return@withLock false
            val tr = toRadioChar ?: return@withLock false
            val def = CompletableDeferred<Boolean>()
            writeDeferred = def
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(tr, protoBytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                tr.value = protoBytes
                @Suppress("DEPRECATION")
                tr.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                g.writeCharacteristic(tr)
            }
            if (!started) {
                writeDeferred = null
                return@withLock false
            }
            val res = withTimeoutOrNull(4000L) { def.await() } ?: false
            writeDeferred = null
            res
        }
        if (ok) triggerDrain()
        return ok
    }

    override suspend fun disconnect() {
        drainJob?.cancel()
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }
}

class MeshtasticTcpTransport(
    private val host: String,
    private val port: Int = MeshtasticProto.DEFAULT_TCP_PORT
) : MeshtasticTransport {

    override val type = TransportType.WIFI_TCP
    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState = _connectionState.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<ByteArray>(0, 128, BufferOverflow.DROP_OLDEST)
    override val incomingPackets = _incomingPackets.asSharedFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    override val statusMessage = _statusMessage.asStateFlow()

    private var socket: Socket? = null
    private var out: OutputStream? = null
    private var readJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val decoder = MeshtasticProto.StreamFrameDecoder()

    override suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        _connectionState.value = ConnectionState.CONNECTING
        try {
            val s = Socket()
            s.connect(InetSocketAddress(host, port), 6000)
            socket = s
            out = s.getOutputStream()
            val input: InputStream = s.getInputStream()
            decoder.reset()
            _connectionState.value = ConnectionState.CONNECTED
            _statusMessage.value = "Meshtastic TCP connected ($host:$port)"
            readJob = scope.launch {
                val buf = ByteArray(2048)
                try {
                    while (isActive) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (n > 0) {
                            decoder.feed(buf.copyOfRange(0, n)).forEach { _incomingPackets.tryEmit(it) }
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    _connectionState.value = ConnectionState.DISCONNECTED
                }
            }
            true
        } catch (e: Exception) {
            _statusMessage.value = "Meshtastic TCP error: ${e.message}"
            _connectionState.value = ConnectionState.DISCONNECTED
            false
        }
    }

    override suspend fun sendToRadio(protoBytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        try {
            val o = out ?: return@withContext false
            o.write(MeshtasticProto.encodeStreamFrame(protoBytes))
            o.flush()
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun disconnect() {
        readJob?.cancel()
        withContext(Dispatchers.IO) {
            try { socket?.close() } catch (_: Exception) {}
        }
        socket = null
        out = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }
}

class MeshtasticSimulatedTransport : MeshtasticTransport {
    override val type = TransportType.SIMULATED
    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val connectionState = _connectionState.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<ByteArray>(0, 128, BufferOverflow.DROP_OLDEST)
    override val incomingPackets = _incomingPackets.asSharedFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    override val statusMessage = _statusMessage.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override suspend fun connect(): Boolean {
        _connectionState.value = ConnectionState.CONNECTING
        delay(200)
        _connectionState.value = ConnectionState.CONNECTED
        _statusMessage.value = "Meshtastic Simulator active"
        return true
    }

    override suspend fun sendToRadio(protoBytes: ByteArray): Boolean {
        val fields = ProtoWire.readFields(protoBytes)
        if (fields.any { it.number == 3 }) {
            // want_config_id -> emit MyInfo, Channel 0, Sample Nodes, Sample TextMsg, ConfigComplete
            scope.launch {
                delay(80)
                val myInfo = ProtoWire.Writer().apply {
                    writeBytes(3, ProtoWire.Writer().apply { writeUInt32(1, 0xA1B2C3D4L) }.toByteArray())
                }.toByteArray()
                _incomingPackets.tryEmit(myInfo)

                val ch0 = ProtoWire.Writer().apply {
                    writeBytes(10, ProtoWire.Writer().apply {
                        writeInt32(1, 0)
                        writeBytes(2, ProtoWire.Writer().apply { writeString(3, "LongFast") }.toByteArray())
                        writeInt32(3, 1)
                    }.toByteArray())
                }.toByteArray()
                _incomingPackets.tryEmit(ch0)

                val node1 = buildSimNode(0x11223344L, "!11223344", "Ridge-Base", "RDGE", 47.615, -122.340, 8.25f, 92, 4.11f)
                val node2 = buildSimNode(0x55667788L, "!55667788", "Trail-TBeam", "TRL1", 47.595, -122.310, 4.5f, 76, 3.92f)
                _incomingPackets.tryEmit(node1)
                _incomingPackets.tryEmit(node2)

                val msgData = ProtoWire.Writer().apply {
                    writeInt32(1, MeshtasticProto.PORT_TEXT_MESSAGE)
                    writeString(2, "Meshtastic LongFast check-in from Ridge-Base!")
                }.toByteArray()
                val pkt = ProtoWire.Writer().apply {
                    writeFixed32(1, 0x11223344)
                    writeFixed32(2, MeshtasticProto.BROADCAST_NODE_NUM.toInt())
                    writeUInt32(3, 0L)
                    writeBytes(4, msgData)
                    writeFixed32(6, 9001)
                    writeFloat(8, 8.25f)
                }.toByteArray()
                _incomingPackets.tryEmit(ProtoWire.Writer().apply { writeBytes(2, pkt) }.toByteArray())

                _incomingPackets.tryEmit(ProtoWire.Writer().apply { writeUInt32(7, 12345L) }.toByteArray())
            }
        }
        return true
    }

    private fun buildSimNode(
        num: Long,
        id: String,
        longName: String,
        shortName: String,
        lat: Double,
        lon: Double,
        snr: Float,
        batt: Int,
        volt: Float
    ): ByteArray {
        val user = ProtoWire.Writer().apply {
            writeString(1, id)
            writeString(2, longName)
            writeString(3, shortName)
        }.toByteArray()
        val pos = ProtoWire.Writer().apply {
            writeFixed32(1, (lat * 1e7).toInt())
            writeFixed32(2, (lon * 1e7).toInt())
            writeInt32(3, 120)
        }.toByteArray()
        val dm = ProtoWire.Writer().apply {
            writeUInt32(1, batt.toLong())
            writeFloat(2, volt)
            writeFloat(3, 3.4f)
            writeFloat(4, 1.1f)
        }.toByteArray()
        val nodeInfo = ProtoWire.Writer().apply {
            writeUInt32(1, num)
            writeBytes(2, user)
            writeBytes(3, pos)
            writeFloat(4, snr)
            writeFixed32(5, (System.currentTimeMillis() / 1000L).toInt())
            writeBytes(6, dm)
        }.toByteArray()
        return ProtoWire.Writer().apply { writeBytes(4, nodeInfo) }.toByteArray()
    }

    override suspend fun disconnect() {
        _connectionState.value = ConnectionState.DISCONNECTED
    }
}
