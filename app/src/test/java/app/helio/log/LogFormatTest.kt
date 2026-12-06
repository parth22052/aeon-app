package app.helio

import org.junit.Assert.*
import org.junit.Test

class LogFormatTest {
    @Test fun lineHasTagMessageAndStack() {
        val s = LogFormat.line(0L, "sync", "failed", IllegalStateException("boom"))
        assertTrue(s.contains("[sync] failed")); assertTrue(s.contains("IllegalStateException: boom"))
    }
    @Test fun appendKeepsNewestWithinLimit() {
        var log = ""
        repeat(100) { log = LogFormat.append(log, "line$it", 120) }
        assertTrue(log.length <= 120); assertTrue(log.contains("line99")); assertFalse(log.contains("line0\n"))
        assertTrue(log.startsWith("line"))
    }
    @Test fun appendOnEmpty() { assertEquals("a\n", LogFormat.append("", "a", 100)) }
}
