package com.example.blehidbridge.ble

import android.bluetooth.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.UUID

class BleManager(private val context: Context) {

    companion object {
        private const val TAG = "BleManager"

        val SERVICE_UUID: UUID = UUID.fromString("8fe5b3d5-2e7f-4a98-2a48-7acc60fe0000")
        val RX_CHAR_UUID: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e62fe0000")
        val TX_CHAR_UUID: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e61fe0000")
        val CCCD_UUID:    UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    enum class State { DISCONNECTED, CONNECTING, CONNECTED }

    interface Listener {
        fun onStateChanged(state: State)
    }

    var listener: Listener? = null

    var state: State = State.DISCONNECTED
        private set(value) {
            field = value
            handler.post { listener?.onStateChanged(value) }
        }

    private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private val handler = Handler(Looper.getMainLooper())

    // ── Public API ────────────────────────────────────────────────────────────

    fun connect(device: BluetoothDevice) {
        state = State.CONNECTING
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        gatt?.disconnect()
    }

    fun send(data: ByteArray): Boolean {
        if (state != State.CONNECTED) return false
        val char = rxChar ?: return false
        val g    = gatt   ?: return false

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(char, data, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            char.value = data
            @Suppress("DEPRECATION")
            char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            @Suppress("DEPRECATION")
            g.writeCharacteristic(char)
        }
    }

    // ── GATT callbacks ────────────────────────────────────────────────────────

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    Log.i(TAG, "GATT connected, discovering services")
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    Log.i(TAG, "GATT disconnected status=$status")
                    rxChar = null
                    gatt.close()
                    this@BleManager.gatt = null
                    state = State.DISCONNECTED
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.e(TAG, "Service discovery failed: $status")
                gatt.disconnect(); return
            }

            // Log every discovered service and characteristic for diagnostics
            for (svc in gatt.services) {
                Log.d(TAG, "SVC ${svc.uuid}")
                for (ch in svc.characteristics) {
                    val props = buildString {
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_READ   != 0) append("READ ")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE  != 0) append("WRITE ")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) append("WRITE_NR ")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) append("NOTIFY ")
                        if (ch.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) append("INDICATE ")
                    }
                    Log.d(TAG, "  CHAR ${ch.uuid}  props=[$props]")
                }
            }

            val service = gatt.getService(SERVICE_UUID)
            if (service == null) {
                Log.e(TAG, "Serial service $SERVICE_UUID NOT FOUND")
                gatt.disconnect(); return
            }
            Log.i(TAG, "Serial service found")

            // Find RX char: prefer hardcoded UUID, fall back to any writable char in the service
            var rx = service.getCharacteristic(RX_CHAR_UUID)
            if (rx == null) {
                Log.w(TAG, "RX UUID $RX_CHAR_UUID not found, scanning for writable char")
                rx = service.characteristics.firstOrNull { ch ->
                    ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0 ||
                    ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
                }
            }
            if (rx == null) { Log.e(TAG, "No writable characteristic found"); gatt.disconnect(); return }
            Log.i(TAG, "RX char: ${rx.uuid}")
            rxChar = rx

            // Find TX char: prefer hardcoded UUID, fall back to any notifiable/indicatable char
            var tx = service.getCharacteristic(TX_CHAR_UUID)
            if (tx == null) {
                Log.w(TAG, "TX UUID $TX_CHAR_UUID not found, scanning for notifiable char")
                tx = service.characteristics.firstOrNull { ch ->
                    ch.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 ||
                    ch.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
                }
            }

            if (tx != null) {
                Log.i(TAG, "TX char: ${tx.uuid}, subscribing to notifications")
                gatt.setCharacteristicNotification(tx, true)
                val cccd = tx.getDescriptor(CCCD_UUID)
                if (cccd != null) {
                    val value = if (tx.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0)
                        BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                    else
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(cccd, value)
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = value
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }
                    return  // wait for onDescriptorWrite
                }
            }
            gatt.requestMtu(185)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            Log.i(TAG, "CCCD written status=$status, requesting MTU")
            gatt.requestMtu(185)
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            Log.i(TAG, "MTU=$mtu status=$status → CONNECTED")
            state = State.CONNECTED
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            Log.i(TAG, "write ${characteristic.uuid} status=$status")
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            Log.i(TAG, "changed (notify) ${characteristic.uuid} len=${characteristic.value?.size}")
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            Log.i(TAG, "changed (notify) ${characteristic.uuid} len=${value.size}")
        }

    }
}
