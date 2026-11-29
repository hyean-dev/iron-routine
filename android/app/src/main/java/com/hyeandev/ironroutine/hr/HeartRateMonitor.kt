package com.hyeandev.ironroutine.hr

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import com.hyeandev.ironroutine.model.HeartRateParser
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * 표준 BLE 심박 서비스(0x180D)로 폴라 H10 심박을 받는다. (폴라 SDK 없이 동작)
 * 권한 확인은 호출하는 쪽(UI)에서 끝낸 뒤 connect()를 부른다.
 */
@SuppressLint("MissingPermission")
class HeartRateMonitor(private val context: Context) {

    enum class Status { IDLE, SCANNING, CONNECTING, CONNECTED, RECONNECTING, BT_OFF, NOT_FOUND, NO_BT }

    data class State(
        val status: Status = Status.IDLE,
        val bpm: Int? = null,
        val name: String? = null,
        val address: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _samples = MutableSharedFlow<Int>(extraBufferCapacity = 64)
    val samples: SharedFlow<Int> = _samples.asSharedFlow()

    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var target: BluetoothDevice? = null
    private var wantConnected = false
    private var scanning = false

    fun connect(savedAddress: String?) {
        val adapter = manager?.adapter ?: run { set(Status.NO_BT); return }
        if (!adapter.isEnabled) { set(Status.BT_OFF); return }
        wantConnected = true
        if (savedAddress != null && BluetoothAdapterCompat.isValid(savedAddress)) {
            connectTo(adapter.getRemoteDevice(savedAddress))
        } else {
            scan()
        }
    }

    /** 저장된 기기를 무시하고 주변 심박계를 새로 찾기 */
    fun scan() {
        val adapter = manager?.adapter ?: run { set(Status.NO_BT); return }
        if (!adapter.isEnabled) { set(Status.BT_OFF); return }
        val scanner = adapter.bluetoothLeScanner ?: run { set(Status.BT_OFF); return }
        wantConnected = true
        stopScan()
        closeGatt()
        _state.value = State(Status.SCANNING)
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(HR_SERVICE)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanning = true
        scanner.startScan(filters, settings, scanCallback)
        handler.postDelayed(scanTimeout, 15_000)
    }

    fun disconnect() {
        wantConnected = false
        handler.removeCallbacksAndMessages(null)
        stopScan()
        closeGatt()
        _state.value = State(Status.IDLE)
    }

    private val scanTimeout = Runnable {
        if (scanning) {
            stopScan()
            set(Status.NOT_FOUND)
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!scanning) return
            val name = result.device.name ?: result.scanRecord?.deviceName ?: ""
            // 폴라 우선. 이름이 없거나 다른 심박계여도 심박 서비스면 연결
            stopScan()
            handler.removeCallbacks(scanTimeout)
            _state.value = _state.value.copy(name = name.ifEmpty { null })
            connectTo(result.device)
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            set(Status.NOT_FOUND)
        }
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        runCatching { manager?.adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    private fun connectTo(device: BluetoothDevice) {
        target = device
        closeGatt()
        _state.value = _state.value.copy(
            status = if (_state.value.status == Status.RECONNECTING) Status.RECONNECTING else Status.CONNECTING,
            address = device.address,
            name = device.name ?: _state.value.name,
        )
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private fun closeGatt() {
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
    }

    private fun scheduleReconnect() {
        if (!wantConnected) return
        val dev = target ?: return
        _state.value = _state.value.copy(status = Status.RECONNECTING, bpm = null)
        handler.postDelayed({ if (wantConnected) connectTo(dev) }, 3_000)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                handler.post { g.discoverServices() }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                handler.post {
                    if (gatt == g) {
                        runCatching { g.close() }
                        gatt = null
                    }
                    scheduleReconnect()
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val ch = g.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT)
            if (ch == null) {
                handler.post { set(Status.NOT_FOUND); closeGatt(); wantConnected = false }
                return
            }
            g.setCharacteristicNotification(ch, true)
            val cccd = ch.getDescriptor(CCCD) ?: return
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
            _state.value = _state.value.copy(
                status = Status.CONNECTED,
                name = g.device.name ?: _state.value.name,
                address = g.device.address,
            )
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            onHr(value)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                ch.value?.let { onHr(it) }
            }
        }
    }

    private fun onHr(value: ByteArray) {
        val bpm = HeartRateParser.parse(value) ?: return
        _state.value = _state.value.copy(status = Status.CONNECTED, bpm = bpm)
        _samples.tryEmit(bpm)
    }

    private fun set(status: Status) {
        _state.value = _state.value.copy(status = status, bpm = null)
    }

    private object BluetoothAdapterCompat {
        fun isValid(address: String) = android.bluetooth.BluetoothAdapter.checkBluetoothAddress(address)
    }

    companion object {
        val HR_SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        val HR_MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
