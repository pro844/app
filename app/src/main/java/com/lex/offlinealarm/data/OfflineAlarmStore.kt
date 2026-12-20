package com.lex.offlinealarm.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import com.lex.offlinealarm.alarm.AlarmPolicy
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "offline_alarm")

data class AlarmSettings(
    val intervalMinutes: Int = 25,
    val enabled: Boolean = false,
    val nextAlarmAt: Long = 0L,
    val journal: String = "",
    val bleEnabled: Boolean = false,
    val bleDeviceName: String = "",
    val bleServiceUuid: String = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E",
    val bleNotifyUuid: String = "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"
)

class OfflineAlarmStore(private val context: Context) {
    private val intervalKey = intPreferencesKey("interval_minutes")
    private val enabledKey = booleanPreferencesKey("enabled")
    private val nextAlarmKey = androidx.datastore.preferences.core.longPreferencesKey("next_alarm_at")
    private val journalKey = stringPreferencesKey("journal")
    private val bleEnabledKey = booleanPreferencesKey("ble_enabled")
    private val bleDeviceNameKey = stringPreferencesKey("ble_device_name")
    private val bleServiceUuidKey = stringPreferencesKey("ble_service_uuid")
    private val bleNotifyUuidKey = stringPreferencesKey("ble_notify_uuid")

    val settings: Flow<AlarmSettings> = context.dataStore.data.map { prefs ->
        AlarmSettings(
            intervalMinutes = AlarmPolicy.normalizeIntervalMinutes(prefs[intervalKey] ?: 25),
            enabled = prefs[enabledKey] ?: false,
            nextAlarmAt = prefs[nextAlarmKey] ?: 0L,
            journal = prefs[journalKey] ?: "",
            bleEnabled = prefs[bleEnabledKey] ?: false,
            bleDeviceName = prefs[bleDeviceNameKey].orEmpty(),
            bleServiceUuid = prefs[bleServiceUuidKey] ?: "6E400001-B5A3-F393-E0A9-E50E24DCCA9E",
            bleNotifyUuid = prefs[bleNotifyUuidKey] ?: "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"
        )
    }

    suspend fun setInterval(minutes: Int) {
        context.dataStore.edit { it[intervalKey] = AlarmPolicy.normalizeIntervalMinutes(minutes) }
    }

    suspend fun setEnabled(enabled: Boolean) {
        context.dataStore.edit { it[enabledKey] = enabled }
    }

    suspend fun setNextAlarmAt(timeMillis: Long) {
        context.dataStore.edit { it[nextAlarmKey] = timeMillis }
    }

    suspend fun setBleEnabled(enabled: Boolean) {
        context.dataStore.edit { it[bleEnabledKey] = enabled }
    }

    suspend fun setBleConfig(deviceName: String, serviceUuid: String, notifyUuid: String) {
        val normalizedServiceUuid = serviceUuid.trim().ifEmpty {
            "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
        }.let { value ->
            runCatching { java.util.UUID.fromString(value).toString().uppercase() }
                .getOrElse { "6E400001-B5A3-F393-E0A9-E50E24DCCA9E" }
        }
        val normalizedNotifyUuid = notifyUuid.trim().ifEmpty {
            "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"
        }.let { value ->
            runCatching { java.util.UUID.fromString(value).toString().uppercase() }
                .getOrElse { "6E400003-B5A3-F393-E0A9-E50E24DCCA9E" }
        }
        context.dataStore.edit { prefs ->
            prefs[bleDeviceNameKey] = deviceName.trim()
            prefs[bleServiceUuidKey] = normalizedServiceUuid
            prefs[bleNotifyUuidKey] = normalizedNotifyUuid
        }
    }

    suspend fun appendJournal(message: String) {
        context.dataStore.edit { prefs ->
            val old = prefs[journalKey].orEmpty()
            val entries = (if (old.isBlank()) emptyList() else old.split("\n"))
                .take(49)
            prefs[journalKey] = (listOf(message) + entries).joinToString("\n")
        }
    }
}
