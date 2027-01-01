package com.soundly.ui.componentes

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerFormatTest {

    @Test
    fun `countdown rounds up and reaches zero only at the end`() {
        assertEquals("15:00", formatCountdown(900_000L))
        assertEquals("15:00", formatCountdown(899_001L))
        assertEquals("00:01", formatCountdown(1L))
        assertEquals("00:00", formatCountdown(0L))
    }

    @Test
    fun `countdown shows hours only when needed`() {
        assertEquals("1:30:05", formatCountdown(5_405_000L))
        assertEquals("59:59", formatCountdown(3_599_000L))
    }
}
