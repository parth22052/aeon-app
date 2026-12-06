package app.helio

import org.junit.Assert.*
import org.junit.Test

class LogFormatTest {
    @Test fun lineHasTagMessageAndStack() {
        val s = LogFormat.line(0L, "sync", "failed", IllegalStateException("boom"))
        assertTrue(s.contains("[sync] failed")); assertTrue(s.contains("IllegalStateException: boom"))
    }
    @Test fun scrubRemovesNumbersEmailsAndTokens() {
        val s = LogFormat.scrub("failed for a.b@c.com value 61.5 bpm token ABCDEFGHIJKLMNOPQRSTUVWXYZ012345")
        assertFalse(s.contains("@")); assertFalse(s.any { it.isDigit() }); assertTrue(s.contains("<email>")); assertTrue(s.contains("<token>"))
    }
    @Test fun exceptionMessageIsScrubbedButTypeKept() {
        val s = LogFormat.line(0L, "x", "m", IllegalStateException("resting hr 58 for user@x.com"))
        val head = s.lines().first { it.contains("IllegalStateException") }
        assertFalse(head.contains("58")); assertFalse(s.contains("user@x.com"))
    }
    @Test fun appendKeepsNewestWithinLimit() {
        var log = ""
        repeat(100) { log = LogFormat.append(log, "line$it", 120) }
        assertTrue(log.length <= 120); assertTrue(log.contains("line99")); assertFalse(log.contains("line0\n"))
        assertTrue(log.startsWith("line"))
    }
    @Test fun appendOnEmpty() { assertEquals("a\n", LogFormat.append("", "a", 100)) }
}
