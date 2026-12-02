// Actual Android — BLE real con APIs del SDK (sin librerías nuevas, sin WiFi, sin tokens).
// Escanea "WAYKI_SOS", conecta GATT, suscribe notify. Al recibir "SOS!" avisa onPress.
@file:Suppress("SpellCheckingInspection", "MissingPermission")
package com.gowayki.nesh.app.features.sos.domain.model

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

// Context de app registrado desde MainActivity (sin romper DI existente).
object AndroidSosContext {
    var appContext: Context? = null
}

private class AndroidBleSosClient(
    private val appContext: Context,
) : BleSosClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(SosBleState())
    override val state: StateFlow<SosBleState> = _state.asStateFlow()

    private var onPress: (PressType) -> Unit = { _ -> }
    private var gatt: BluetoothGatt? = null
    /** Dirección que ya está abriendo GATT; impide dos conexiones simultáneas. */
    @Volatile private var connectingAddress: String? = null
    private var scanning = false
    private var scanTimeout: Job? = null
    override var autoJoin: Boolean = true

    // Dispositivos vistos en el scan actual (estilo WiFi).
    private val found = mutableMapOf<String, BleDevice>()
    private val _devices = MutableStateFlow(emptyList<BleDevice>())
    override val devices: StateFlow<List<BleDevice>> = _devices.asStateFlow()

    private fun publishDevices() {
        _devices.value = found.values.sortedWith(
            compareByDescending<BleDevice> { it.isSos }.thenByDescending { it.rssi },
        )
    }

    private val btAdapter: BluetoothAdapter? by lazy {
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }

    private val scanCb = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val address = result.device.address ?: return
            val name = result.device.name ?: result.scanRecord?.deviceName
            val matchesName = (name == SosBleConfig.DEVICE_NAME) ||
                name?.startsWith(SosBleConfig.DEVICE_NAME_PREFIX, ignoreCase = true) == true
            val matchesService = result.scanRecord?.serviceUuids?.any {
                it.uuid.toString().equals(SosBleConfig.SERVICE_UUID, ignoreCase = true)
            } == true
            val isSos = matchesName || matchesService
            // Lista estilo WiFi: se muestra todo lo cercano con nombre.
            if (name != null || isSos) {
                found[address] = BleDevice(
                    name = name ?: SosBleConfig.DEVICE_NAME,
                    address = address,
                    rssi = result.rssi,
                    isSos = isSos,
                )
                publishDevices()
            }
            // Android puede entregar varios resultados aun después de stopScan().
            // Solo el primero puede iniciar una conexión; los demás no reemplazan
            // al ESP32 ya elegido.
            if (isSos && autoJoin && gatt == null && connectingAddress == null && !_state.value.connected) {
                stopScan()
                connect(address)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _state.value = _state.value.copy(scanning = false, error = "Scan falló ($errorCode)")
        }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            // Callbacks atrasados de una conexión ya cerrada no pueden modificar
            // el estado ni desconectar el ESP32 seleccionado después.
            if (gatt !== this@AndroidBleSosClient.gatt) {
                runCatching { gatt.close() }
                return
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connectingAddress = null
                scope.launch {
                    _state.value = _state.value.copy(
                        connected = true,
                        deviceName = gatt.device.name ?: SosBleConfig.DEVICE_NAME,
                        deviceAddress = gatt.device.address,
                        error = null,
                    )
                }
                try {
                    gatt.discoverServices()
                } catch (e: Exception) {
                    e.printStackTrace()
                    scope.launch {
                        _state.value = _state.value.copy(error = "Error descubriendo servicios: ${e.message}")
                    }
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connectingAddress = null
                this@AndroidBleSosClient.gatt = null
                runCatching { gatt.close() }
                scope.launch {
                    _state.value = _state.value.copy(connected = false, deviceName = null, deviceAddress = null)
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                scope.launch {
                    _state.value = _state.value.copy(error = "Error descubriendo servicios: $status")
                }
                return
            }
            val svc = gatt.getService(UUID.fromString(SosBleConfig.SERVICE_UUID)) ?: return
            val ch = svc.getCharacteristic(UUID.fromString(SosBleConfig.CHAR_UUID)) ?: return
            try {
                gatt.setCharacteristicNotification(ch, true)
                // Descriptor CCCD para activar notify.
                val cccd = ch.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                if (cccd != null) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        gatt.writeDescriptor(cccd, android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                scope.launch {
                    _state.value = _state.value.copy(error = "Error configurando notificaciones: ${e.message}")
                }
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            handleBytes(characteristic.value)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleBytes(value)
        }
    }

    private fun handleBytes(bytes: ByteArray?) {
        val txt = runCatching { bytes?.toString(Charsets.UTF_8)?.trim() }.getOrNull() ?: return
        // El firmware coalesce los clicks y manda un payload por gesto:
        //   "SOS!"        -> 1 clic  -> grabar audio
        //   "SOS_TRIPLE"  -> 3 clics -> punto GPS + alerta
        //   "SOS_ALERT"   -> unidad cercana en emergencia
        // Despachamos directo por payload (el conteo de triples vive en el firmware).
        val press = when {
            txt.equals(SosBleConfig.PAYLOAD_TRIPLE, ignoreCase = true) -> PressType.TRIPLE
            txt.equals(SosBleConfig.PAYLOAD_REMOTE, ignoreCase = true) -> PressType.REMOTE
            txt == SosBleConfig.PRESS_PAYLOAD || txt == "1" || txt.contains("SOS", ignoreCase = true) -> PressType.SINGLE
            else -> return
        }
        val now = System.currentTimeMillis()
        scope.launch {
            val s = _state.value
            _state.value = s.copy(
                lastPressAt = now,
                pressCount = s.pressCount + 1,
                lastPressTime = now,
            )
            try {
                onPress(press)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun startScan() {
        val adapter = btAdapter
        if (adapter == null || !adapter.isEnabled) {
            _state.value = _state.value.copy(error = "Activa el Bluetooth")
            return
        }
        try {
            val scanner = adapter.bluetoothLeScanner ?: run {
                _state.value = _state.value.copy(error = "Sin scanner BLE")
                return
            }
            stopScan()
            found.clear()
            publishDevices()
            scanning = true
            _state.value = _state.value.copy(scanning = true, error = null)
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, scanCb)
            // El scan no queda eterno si el ESP32 está apagado: corta a los 20 s.
            scanTimeout?.cancel()
            scanTimeout = scope.launch {
                delay(20_000)
                stopScan()
            }
        } catch (e: SecurityException) {
            _state.value = _state.value.copy(scanning = false, error = "Faltan permisos BLE/ubicación")
        } catch (e: Exception) {
            _state.value = _state.value.copy(scanning = false, error = "Error al escanear: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    override fun stop() {
        stopScan()
        closeCurrentGatt()
        scope.launch {
            _state.value = _state.value.copy(connected = false, scanning = false, deviceName = null, deviceAddress = null, pendingPressCount = 0)
        }
    }

    // Conexión manual desde la lista estilo WiFi.
    @SuppressLint("MissingPermission")
    override fun connectDevice(address: String) {
        if (_state.value.connected && _state.value.deviceAddress == address) return
        if (connectingAddress == address) return
        stopScan()
        // Cambiar manualmente de placa cierra la anterior ANTES de iniciar la nueva.
        closeCurrentGatt()
        // Con la placa vieja cerrada dejamos de estar conectados: si no, el
        // guardia de connect() descarta la nueva y la UI muestra una conexión
        // falsa que no entrega pulsaciones SOS.
        _state.value = _state.value.copy(
            connected = false,
            deviceName = found[address]?.name,
            deviceAddress = address,
            error = null,
        )
        connect(address)
    }

    override fun setOnPress(listener: (PressType) -> Unit) {
        onPress = listener
    }

    @SuppressLint("MissingPermission")
    private fun connect(address: String) {
        if (gatt != null || connectingAddress != null || _state.value.connected) return
        try {
            val device = btAdapter?.getRemoteDevice(address) ?: return
            connectingAddress = address
            gatt = device.connectGatt(appContext, false, gattCb, BluetoothDeviceTransportSafe)
            // Pide prioridad alta: notificaciones SOS más fiables y rápidas.
            try { gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) } catch (_: Exception) {}
        } catch (e: SecurityException) {
            connectingAddress = null
            _state.value = _state.value.copy(error = "Sin permiso BLUETOOTH_CONNECT")
        } catch (e: Exception) {
            connectingAddress = null
            _state.value = _state.value.copy(error = "Error de conexión: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeCurrentGatt() {
        val previous = gatt
        // Anular la referencia primero hace inocuos los callbacks tardíos.
        gatt = null
        connectingAddress = null
        try { previous?.disconnect() } catch (_: SecurityException) {}
        try { previous?.close() } catch (_: Exception) {}
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        scanTimeout?.cancel()
        scanTimeout = null
        try { btAdapter?.bluetoothLeScanner?.stopScan(scanCb) } catch (_: Exception) {}
        scope.launch { _state.value = _state.value.copy(scanning = false) }
    }

    // Compat: en API 23+ el transporte LE es default con connectGatt(ctx, autoConnect, cb).
    companion object {
        private const val BluetoothDeviceTransportSafe = 2 // TRANSPORT_LE
    }

    @Suppress("unused")
    fun destroy() = scope.cancel()
}

// Factory llamada desde common. Si MainActivity aún no registró contexto,
// devuelve un Noop para no crashear Preview/tests.
actual fun createBleSosClient(): BleSosClient {
    val ctx = AndroidSosContext.appContext ?: return NoopBleSosClient()
    return AndroidBleSosClient(ctx)
}
