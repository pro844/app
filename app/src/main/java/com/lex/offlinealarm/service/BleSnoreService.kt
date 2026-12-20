package com.lex.offlinealarm.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lex.offlinealarm.data.OfflineAlarmStore
import com.lex.offlinealarm.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

class BleSnoreService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var deviceName = ""
    private var serviceUuid = UUID.fromString(DEFAULT_SERVICE_UUID)
    private var notifyUuid = UUID.fromString(DEFAULT_NOTIFY_UUID)
    private var alarmActive = false

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name
            if (deviceName.isNotBlank() && name != deviceName) return
            stopScan()
            connect(result.device)
        }

        override fun onScanFailed(errorCode: Int) {
            appendJournal("BLE scan failed: $errorCode")
            handler.postDelayed({ startScan() }, 5_000)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                appendJournal("BLE connected to ${gatt.device.name ?: gatt.device.address}")
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                appendJournal("BLE disconnected")
                this@BleSnoreService.gatt = null
                handler.postDelayed({ startScan() }, 2_000)
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val service = gatt.getService(serviceUuid)
            val characteristic = service?.getCharacteristic(notifyUuid)
            if (characteristic == null) {
                appendJournal("BLE characteristic not found")
                gatt.disconnect()
                return
            }

            gatt.setCharacteristicNotification(characteristic, true)
            val descriptor = characteristic.getDescriptor(CCCD_UUID)
            if (descriptor != null) {
                if (Build.VERSION.SDK_INT >= 33) {
                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
            }
            appendJournal("BLE notifications enabled")
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handlePayload(value.toString(Charsets.UTF_8))
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            handlePayload(characteristic.value?.toString(Charsets.UTF_8).orEmpty())
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        scanner = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeScanner
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground()
        loadConfigAndScan()
        return START_STICKY
    }

    private fun startForeground() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Snore BLE monitor")
            .setContentText("Waiting for ESP32 alerts")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun loadConfigAndScan() {
        scope.launch {
            val settings = OfflineAlarmStore(applicationContext).settings.first()
            deviceName = settings.bleDeviceName
            serviceUuid = try {
                UUID.fromString(settings.bleServiceUuid)
            } catch (_: IllegalArgumentException) {
                appendJournal("Invalid BLE service UUID; using Nordic UART default")
                UUID.fromString(DEFAULT_SERVICE_UUID)
            }
            notifyUuid = try {
                UUID.fromString(settings.bleNotifyUuid)
            } catch (_: IllegalArgumentException) {
                appendJournal("Invalid BLE notify UUID; using Nordic UART default")
                UUID.fromString(DEFAULT_NOTIFY_UUID)
            }
            handler.post { startScan() }
        }
    }

    private fun startScan() {
        if (!hasScanPermission() || !hasConnectPermission()) {
            appendJournal("BLE permissions missing")
            return
        }
        if (scanner == null) {
            appendJournal("Bluetooth is unavailable")
            return
        }
        try {
            scanner?.startScan(scanCallback)
            appendJournal("BLE scan started")
        } catch (t: Throwable) {
            appendJournal("BLE scan error: ${t.message}")
        }
    }

    private fun stopScan() {
        if (hasScanPermission()) scanner?.stopScan(scanCallback)
    }

    private fun connect(device: BluetoothDevice) {
        appendJournal("BLE found ${device.name ?: device.address}")
        gatt?.close()
        gatt = if (Build.VERSION.SDK_INT >= 23) {
            device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            @Suppress("DEPRECATION")
            device.connectGatt(this, false, gattCallback)
        }
    }

    private fun handlePayload(payload: String) {
        val normalized = payload
            .replace('\u0000', ' ')
            .trim()
            .uppercase()
        appendJournal("BLE payload: $normalized")

        val packets = normalized
            .split(Regex("[,;\\r\\n\\s]+"))
            .map(String::trim)
            .filter(String::isNotEmpty)

        if (packets.any { it == "SNORE_ON" || it == "1" || it == "ON" }) {
            if (!alarmActive) {
                alarmActive = true
                startForegroundService(Intent(this, AlarmService::class.java).apply {
                    action = AlarmService.ACTION_RING
                })
            }
        } else if (packets.any { it == "SNORE_OFF" || it == "0" || it == "OFF" }) {
            if (alarmActive) {
                alarmActive = false
                startService(Intent(this, AlarmService::class.java).apply {
                    action = AlarmService.ACTION_STOP
                })
            }
        }
    }

    private fun hasScanPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 31) {
            return ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
        return ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.BLUETOOTH_SCAN
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasConnectPermission(): Boolean {
        return Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun appendJournal(message: String) {
        scope.launch { OfflineAlarmStore(applicationContext).appendJournal(message) }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "BLE snore monitor",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        stopScan()
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "ble_snore_monitor"
        const val NOTIFICATION_ID = 8202
        const val DEFAULT_SERVICE_UUID = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
        const val DEFAULT_NOTIFY_UUID = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
    }
}
