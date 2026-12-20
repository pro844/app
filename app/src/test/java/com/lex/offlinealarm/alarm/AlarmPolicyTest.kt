package com.lex.offlinealarm.alarm

import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmPolicyTest {
    @Test
    fun intervalBelowMinimumIsClamped() {
        assertEquals(1, AlarmPolicy.normalizeIntervalMinutes(0))
    }

    @Test
    fun intervalAboveMaximumIsClamped() {
        assertEquals(1440, AlarmPolicy.normalizeIntervalMinutes(5000))
    }

    @Test
    fun validIntervalIsPreserved() {
        assertEquals(25, AlarmPolicy.normalizeIntervalMinutes(25))
    }
}
