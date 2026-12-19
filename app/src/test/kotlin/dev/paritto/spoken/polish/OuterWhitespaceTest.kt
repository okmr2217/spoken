package dev.paritto.spoken.polish

import org.junit.Assert.assertEquals
import org.junit.Test

class OuterWhitespaceTest {
    @Test
    fun restoresLeadingAndTrailing() {
        assertEquals("  \n結果です\n\n", restoreOuterWhitespace("  \nえーと元の文\n\n", "結果です"))
    }

    @Test
    fun dropsWhitespaceAddedByTheModel() {
        assertEquals("結果です\n", restoreOuterWhitespace("元の文\n", "\n結果です \n\n"))
    }

    @Test
    fun noOuterWhitespace() {
        assertEquals("結果", restoreOuterWhitespace("元", "結果"))
    }

    @Test
    fun keepsInnerWhitespace() {
        assertEquals("a\n\nb\t\n", restoreOuterWhitespace("x\t\n", "a\n\nb"))
    }
}
