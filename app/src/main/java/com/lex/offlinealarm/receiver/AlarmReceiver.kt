package com.lex.offlinealarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.lex.offlinealarm.alarm.AlarmScheduler
import com.lex.offlinealarm.data.OfflineAlarmStore
import com.lex.offlinealarm.service.AlarmService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val wakeLock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OfflineAlarm::AlarmReceiver")
        wakeLock.acquire(10_000)

        val pending = goAsync()
        scope.launch {
            try {
                val store = OfflineAlarmStore(context.applicationContext)
                val settings = store.settings.first()
                store.appendJournal("Будильник спрацював: ${System.currentTimeMillis()}")

                if (settings.enabled) {
                    val nextAlarmAt = System.currentTimeMillis() + settings.intervalMinutes * 60_000L
                    AlarmScheduler(context.applicationContext).schedule(nextAlarmAt)
                    store.setNextAlarmAt(nextAlarmAt)
                }

                context.startForegroundService(Intent(context, AlarmService::class.java).apply {
                    action = AlarmService.ACTION_RING
                })
            } catch (t: Throwable) {
                OfflineAlarmStore(context.applicationContext).appendJournal("Помилка будильника: ${t.message}")
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
                pending.finish()
            }
        }
    }
}
