package com.lex.offlinealarm.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lex.offlinealarm.alarm.AlarmPolicy
import com.lex.offlinealarm.alarm.AlarmScheduler
import com.lex.offlinealarm.data.OfflineAlarmStore
import com.lex.offlinealarm.service.AlarmService
import com.lex.offlinealarm.service.BleSnoreService
import com.lex.offlinealarm.vibration.AlarmVibrator
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val blePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AlarmScreen(
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onRequestBlePermissions = {
                            val permissions = if (Build.VERSION.SDK_INT >= 31) {
                                arrayOf(
                                    Manifest.permission.BLUETOOTH_SCAN,
                                    Manifest.permission.BLUETOOTH_CONNECT
                                )
                            } else {
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
                            }
                            blePermissions.launch(permissions)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AlarmScreen(
    onRequestNotificationPermission: () -> Unit,
    onRequestBlePermissions: () -> Unit
) {
    val context = LocalContext.current
    val store = androidx.compose.runtime.remember { OfflineAlarmStore(context.applicationContext) }
    val settings by store.settings.collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Будильник офлайн", style = MaterialTheme.typography.headlineSmall)

        val current = settings
        if (current != null) {
            var intervalText by rememberSaveable(current.intervalMinutes) {
                mutableStateOf(current.intervalMinutes.toString())
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Таймер увімкнено")
                Switch(
                    checked = current.enabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            store.setEnabled(enabled)
                            val scheduler = AlarmScheduler(context.applicationContext)
                            if (enabled) {
                                val interval = intervalText.toIntOrNull()
                                    ?.let(AlarmPolicy::normalizeIntervalMinutes)
                                    ?: current.intervalMinutes
                                val next = System.currentTimeMillis() + interval * 60_000L
                                store.setInterval(interval)
                                store.setNextAlarmAt(next)
                                scheduler.schedule(next)
                                store.appendJournal("Таймер увімкнено; інтервал ${interval} хв")
                            } else {
                                scheduler.cancel()
                                store.setNextAlarmAt(0)
                                store.appendJournal("Таймер вимкнено")
                            }
                        }
                    }
                )
            }

            OutlinedTextField(
                value = intervalText,
                onValueChange = { intervalText = it.filter { char -> char.isDigit() } },
                label = { Text("Інтервал (хвилини)") },
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        val interval = intervalText.toIntOrNull()
                            ?.let(AlarmPolicy::normalizeIntervalMinutes)
                            ?: current.intervalMinutes
                        store.setInterval(interval)
                        val next = System.currentTimeMillis() + interval * 60_000L
                        store.setNextAlarmAt(next)
                        AlarmScheduler(context.applicationContext).schedule(next)
                        store.appendJournal("Schedule set for $next")
                    }
                }
            ) { Text("Зберегти й запланувати") }

            Text("Next: " + if (current.nextAlarmAt > 0) {
                java.text.DateFormat.getDateTimeInstance().format(current.nextAlarmAt)
            } else "Не заплановано")

            HorizontalDivider()
            Text("BLE-датчик хропіння ESP32", style = MaterialTheme.typography.titleMedium)

            var bleName by rememberSaveable(current.bleDeviceName) {
                mutableStateOf(current.bleDeviceName)
            }
            var bleServiceUuid by rememberSaveable(current.bleServiceUuid) {
                mutableStateOf(current.bleServiceUuid)
            }
            var bleNotifyUuid by rememberSaveable(current.bleNotifyUuid) {
                mutableStateOf(current.bleNotifyUuid)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("BLE-монітор увімкнено")
                Switch(
                    checked = current.bleEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            if (enabled && !hasBlePermissions(context)) {
                                onRequestBlePermissions()
                                store.appendJournal("Не надано дозволи Bluetooth")
                                return@launch
                            }
                            store.setBleConfig(bleName, bleServiceUuid, bleNotifyUuid)
                            store.setBleEnabled(enabled)
                            if (enabled) {
                                context.startForegroundService(Intent(context, BleSnoreService::class.java))
                                store.appendJournal("BLE-монітор увімкнено")
                            } else {
                                context.stopService(Intent(context, BleSnoreService::class.java))
                                store.appendJournal("BLE-монітор вимкнено")
                            }
                        }
                    }
                )
            }

            OutlinedTextField(
                value = bleName,
                onValueChange = { bleName = it },
                label = { Text("Назва ESP32 у Bluetooth") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = bleServiceUuid,
                onValueChange = { bleServiceUuid = it },
                label = { Text("UUID служби GATT") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = bleNotifyUuid,
                onValueChange = { bleNotifyUuid = it },
                label = { Text("UUID характеристики сповіщень") },
                modifier = Modifier.fillMaxWidth()
            )

            Button(onClick = onRequestBlePermissions) {
                Text("Надати дозволи Bluetooth")
            }
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                scope.launch {
                    store.setBleConfig(bleName, bleServiceUuid, bleNotifyUuid)
                    store.appendJournal("Налаштування BLE збережено")
                    if (current.bleEnabled) {
                        context.stopService(Intent(context, BleSnoreService::class.java))
                        context.startForegroundService(Intent(context, BleSnoreService::class.java))
                    }
                }
            }) { Text("Зберегти налаштування BLE") }

            HorizontalDivider()
            Text("Діагностика", style = MaterialTheme.typography.titleMedium)

            val exactAllowed = AlarmScheduler(context.applicationContext).exactAlarmAllowed()
            val batteryIgnored = isBatteryOptimizationIgnored(context)
            val notificationsAllowed = Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

            Text("Сповіщення: " + if (notificationsAllowed) "Дозволено" else "Немає дозволу")
            Text("Точні будильники: " + if (exactAllowed) "Дозволено" else "Немає дозволу")
            Text("Оптимізація батареї: " + if (batteryIgnored) "Вимкнена" else "Увімкнена")

            Button(onClick = onRequestNotificationPermission) {
                Text("Дозволити сповіщення")
            }
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= 31) {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            }) { Text("Налаштувати точні будильники") }
            Button(onClick = {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }) { Text("Вимкнути оптимізацію батареї") }

            if (Build.VERSION.SDK_INT >= 34) {
                Button(onClick = {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }) { Text("Дозволити повноекранний будильник") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    scope.launch {
                        val vibrator = AlarmVibrator(context.applicationContext)
                        vibrator.pulseOnce()
                    }
                }) {
                    Text("Перевірити вібрацію")
                }
                Button(onClick = {
                    context.startForegroundService(Intent(context, AlarmService::class.java).apply {
                        action = AlarmService.ACTION_RING
                    })
                }) { Text("Перевірити будильник зараз") }
            }

            Button(onClick = {
                scope.launch {
                    val next = System.currentTimeMillis() + 10_000L
                    AlarmScheduler(context.applicationContext).schedule(next)
                    store.setNextAlarmAt(next)
                    store.appendJournal("10-second test scheduled")
                }
            }) { Text("Будильник через 10 секунд") }

            HorizontalDivider()
            Text("Журнал подій", style = MaterialTheme.typography.titleMedium)
            val journal = current.journal.split("\n").filter(String::isNotBlank)
            if (journal.isEmpty()) Text("Подій поки немає") else {
                journal.take(30).forEach { Text(it) }
            }
        } else {
            Text("Завантаження локальних даних...")
        }
    }
}

private fun hasBlePermissions(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= 31) {
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else {
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}
