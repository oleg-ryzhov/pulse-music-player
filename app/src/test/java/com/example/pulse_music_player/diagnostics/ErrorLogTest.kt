package com.example.pulse_music_player.diagnostics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ErrorLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun smallFileOnlyGrows() {
        val file = File(folder.root, "log.txt")
        appendBounded(file, "one\n", maxBytes = 10, keptBytes = 5)
        appendBounded(file, "two\n", maxBytes = 10, keptBytes = 5)
        assertEquals("one\ntwo\n", file.readText())
    }

    @Test
    fun overgrownFileKeepsItsEndBeforeAppending() {
        val file = folder.newFile()
        file.writeText("abcdefghijkl")
        appendBounded(file, "NEW", maxBytes = 10, keptBytes = 5)
        assertEquals("hijklNEW", file.readText())
    }

    @Test
    fun cuttingDoesNotSplitCharacters() {
        // Each Cyrillic letter is two bytes.
        assertEquals("вг", String(lastBytes("абвг".toByteArray(), 5)))
        assertEquals("ab", String(lastBytes("ab".toByteArray(), 5)))
        assertEquals("b", lastChars("a🎵b", 2))
        assertEquals("🎵b", lastChars("a🎵b", 3))
    }

    @Test
    fun onlyTheStartOfATraceIsRead() {
        assertEquals("abc", readFirst("abcdef".reader(), 3))
        assertEquals("ab", readFirst("ab".reader(), 3))
    }

    @Test
    fun reportSaysWhenThereAreNoCrashes() {
        assertTrue(formatReport("head", null, "").endsWith("No errors recorded."))
        assertTrue("None recorded." in formatReport("head", "", "x"))
    }

    @Test
    fun reportKeepsTheNewestCrashes() {
        val report = formatReport("head", null, "old" + "x".repeat(60_000) + "new")
        assertTrue(report.endsWith("new"))
        assertTrue("old" !in report)
        assertTrue(report.length < 60_100)
    }

    @Test
    fun crashEntryAndReasonNames() {
        assertEquals("t, thread main\nboom\n\n", formatCrash("t", "main", "boom\n"))
        assertEquals("not responding", exitReasonName(6))
        assertEquals("unknown (999)", exitReasonName(999))
    }
}
