package dev.paritto.spoken.recording

import org.junit.Assert.assertEquals
import org.junit.Test

class PcmTest {
    @Test
    fun duration() {
        assertEquals(0L, Pcm.durationMs(0))
        assertEquals(0L, Pcm.durationMs(1))
        assertEquals(60_000L, Pcm.durationMs(1_920_000))
        // 10時間ぶんでも桁あふれしない
        assertEquals(36_000_000L, Pcm.durationMs(36_000L * Pcm.BYTES_PER_SECOND))
    }
}
