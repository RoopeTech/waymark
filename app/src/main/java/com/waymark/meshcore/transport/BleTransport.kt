package com.waymark.meshcore.transport

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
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
import java.util.concurrent.ConcurrentHashMap

@SuppressLint("MissingPermission")
class BleScanner(private val context: Context) {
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
                val name = result.scanRecord?.deviceName ?: dev.name ?: "Unknown BLE"
                val hasNus = result.scanRecord?.serviceUuids?.any {
                    it.uuid == MeshCoreProtocol.BLE_SERVICE_UUID
                } == true
                if (hasNus || name.contains("MeshCore", ignoreCase = true) ||
                    name.contains("Waymark", ignoreCase = true) ||
                    name.contains("T-Deck", ignoreCase = true) ||
                    name.contains("Wio", ignoreCase = true) ||
                    name.contains("Heltec", ignoreCase = true) ||
                    name.contains("ThinkNode", ignoreCase = true)
                ) {
                    val item = DiscoveredDevice(
                        name = name,
                        address = dev.address,
                        rssi = result.rssi,
                        transportType = TransportType.BLE
                    )
                    foundMap[dev.address] = item
                    _devices.value = foundMap.values.sortedByDescending { it.rssi }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                _isScanning.value = false
            }
        }
        scanCallback = callback
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        // Scan broadly so devices without service UUID in adv packet (some boards) still appear
        scanner.startScan(null, settings, callback)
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
class BleTransport(
    private val context: Context,
    private val address: String
) : MeshTransport {

    override val type = TransportType.BLE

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

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var txChar: BluetoothGattCharacteristic? = null

    private val writeMutex = Mutex()
    private var writeDeferred: CompletableDeferred<Boolean>? = null
    private var readyDeferred: CompletableDeferred<Boolean>? = null

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                _statusMessage.value = "Negotiating MTU..."
                gatt.requestMtu(512)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                _connectionState.value = ConnectionState.DISCONNECTED
                _statusMessage.value = "BLE disconnected (status=$status)"
                readyDeferred?.complete(false)
                writeDeferred?.complete(false)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            _statusMessage.value = "Discovering services..."
            gatt.discoverServices()
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _statusMessage.value = "Service discovery failed ($status)"
                readyDeferred?.complete(false)
                return
            }
            val service = gatt.getService(MeshCoreProtocol.BLE_SERVICE_UUID)
            rxChar = service?.getCharacteristic(MeshCoreProtocol.BLE_RX_CHAR_UUID)
            txChar = service?.getCharacteristic(MeshCoreProtocol.BLE_TX_CHAR_UUID)

            if (rxChar == null || txChar == null) {
                _statusMessage.value = "MeshCore NUS service not found"
                readyDeferred?.complete(false)
                return
            }

            gatt.setCharacteristicNotification(txChar, true)
            val descriptor = txChar?.getDescriptor(MeshCoreProtocol.CCCD_UUID)
            if (descriptor != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
            } else {
                _connectionState.value = ConnectionState.CONNECTED
                readyDeferred?.complete(true)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _connectionState.value = ConnectionState.CONNECTED
                _statusMessage.value = "BLE connected"
                readyDeferred?.complete(true)
            } else {
                _statusMessage.value = "Failed to enable notifications ($status)"
                readyDeferred?.complete(false)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            writeDeferred?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                val data = characteristic.value ?: return
                _incomingFrames.tryEmit(data.copyOf())
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            _incomingFrames.tryEmit(value.copyOf())
        }
    }

    override suspend fun connect(): Boolean {
        val adapter = bluetoothManager?.adapter ?: run {
            _statusMessage.value = "Bluetooth unavailable"
            return false
        }
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (e: Exception) {
            _statusMessage.value = "Invalid BLE address"
            return false
        }

        _connectionState.value = ConnectionState.CONNECTING
        repeat(3) { attempt ->
            _statusMessage.value = if (attempt == 0) "Connecting to $address..." else "Retrying BLE (${attempt + 1}/3)..."
            val deferred = CompletableDeferred<Boolean>()
            readyDeferred = deferred

            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)

            val ok = withTimeoutOrNull(12_000L) {
                deferred.await()
            } ?: false

            if (ok) return true
            try {
                gatt?.disconnect()
                gatt?.close()
            } catch (_: Exception) {
            }
            gatt = null
            if (attempt < 2) delay(1500L)
        }
        _statusMessage.value = "BLE connection failed"
        _connectionState.value = ConnectionState.DISCONNECTED
        return false
    }

    override suspend fun sendFrame(frame: ByteArray): Boolean = writeMutex.withLock {
        val g = gatt ?: return false
        val rx = rxChar ?: return false
        val deferred = CompletableDeferred<Boolean>()
        writeDeferred = deferred

        val writeType = if ((rx.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }

        val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(rx, frame, writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            rx.value = frame
            @Suppress("DEPRECATION")
            rx.writeType = writeType
            @Suppress("DEPRECATION")
            g.writeCharacteristic(rx)
        }

        if (!started) {
            writeDeferred = null
            _statusMessage.value = "BLE write rejected (type=$writeType)"
            return false
        }
        val result = withTimeoutOrNull(5_000L) { deferred.await() } ?: false
        writeDeferred = null
        if (!result) {
            _statusMessage.value = "BLE write timed out or failed"
        }
        return result
    }

    override suspend fun disconnect() {
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
        rxChar = null
        txChar = null
        _connectionState.value = ConnectionState.DISCONNECTED
    }
}
