package dev.paritto.spoken.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationTest {
    @Test
    fun formats() {
        assertEquals("0:00", formatDuration(999))
        assertEquals("1:05", formatDuration(65_000))
        assertEquals("59:59", formatDuration(3_599_999))
        assertEquals("1:00:05", formatDuration(3_605_000))
    }
}
