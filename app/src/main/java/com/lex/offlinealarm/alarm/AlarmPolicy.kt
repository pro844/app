package com.lex.offlinealarm.alarm

object AlarmPolicy {
    fun normalizeIntervalMinutes(minutes: Int): Int = minutes.coerceIn(1, 1440)
}
