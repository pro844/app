package com.lex.offlinealarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.lex.offlinealarm.alarm.AlarmScheduler
import com.lex.offlinealarm.data.OfflineAlarmStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val wakeLock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OfflineAlarm::BootReceiver")
        wakeLock.acquire(10_000)

        val pending = goAsync()
        scope.launch {
            try {
                val store = OfflineAlarmStore(context.applicationContext)
                val settings = store.settings.first()
                if (settings.enabled) {
                    val trigger = settings.nextAlarmAt.takeIf { it > System.currentTimeMillis() }
                        ?: (System.currentTimeMillis() + settings.intervalMinutes * 60_000L)
                    AlarmScheduler(context.applicationContext).schedule(trigger)
                    store.setNextAlarmAt(trigger)
                    store.appendJournal("Розклад відновлено після перезавантаження")
                }
            } catch (t: Throwable) {
                OfflineAlarmStore(context.applicationContext)
                    .appendJournal("Boot restore error: ${t.message}")
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
                pending.finish()
            }
        }
    }
}
