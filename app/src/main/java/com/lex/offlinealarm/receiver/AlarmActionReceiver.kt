package com.lex.offlinealarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lex.offlinealarm.alarm.AlarmScheduler
import com.lex.offlinealarm.data.OfflineAlarmStore
import com.lex.offlinealarm.service.AlarmService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AlarmActionReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            val store = OfflineAlarmStore(context.applicationContext)
            when (intent.action) {
                ACTION_SNOOZE -> {
                    val settings = store.settings.first()
                    val next = System.currentTimeMillis() + 5 * 60_000L
                    AlarmScheduler(context.applicationContext).schedule(next)
                    store.setNextAlarmAt(next)
                    store.appendJournal("Будильник відкладено до $next")
                }
                ACTION_DISMISS -> {
                    store.appendJournal("Будильник вимкнено")
                }
            }
            context.startForegroundService(Intent(context, AlarmService::class.java).apply {
                action = AlarmService.ACTION_STOP
            })
            pending.finish()
        }
    }

    companion object {
        const val ACTION_SNOOZE = "com.lex.offlinealarm.SNOOZE"
        const val ACTION_DISMISS = "com.lex.offlinealarm.DISMISS"
    }
}
