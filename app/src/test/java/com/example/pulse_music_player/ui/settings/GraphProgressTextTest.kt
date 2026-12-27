package com.example.pulse_music_player.ui.settings

import com.example.pulse_music_player.data.graph.GraphProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphProgressTextTest {
    private fun progress(songs: Int, measured: Int, unreadable: Int = 0, working: Boolean = false) =
        GraphProgress(songs, measured, unreadable, working)

    @Test
    fun noSongs() {
        assertEquals(
            "No songs yet" to "Pulse measures your songs after it finds them",
            graphProgressText(progress(0, 0))
        )
        assertFalse(canStartGraphs(progress(0, 0)))
    }

    @Test
    fun measuring() {
        val p = progress(10, 3, working = true)
        assertEquals(
            "Measuring songs: 3 of 10" to
                "You can keep using Pulse. It also continues in the background",
            graphProgressText(p)
        )
        assertFalse(canStartGraphs(p))
    }

    @Test
    fun waiting() {
        val p = progress(10, 3)
        assertEquals("3 of 10 songs measured" to "Tap to continue now", graphProgressText(p))
        assertTrue(canStartGraphs(p))
    }

    @Test
    fun done() {
        assertEquals(
            "All 10 songs measured" to "Open a song's details to see its graph",
            graphProgressText(progress(10, 10))
        )
        assertEquals("1 song measured", graphProgressText(progress(1, 1)).first)
        assertFalse(canStartGraphs(progress(10, 10)))
    }

    @Test
    fun doneWithUnreadableSongs() {
        val p = progress(10, 10, unreadable = 2)
        assertEquals(
            "8 of 10 songs measured" to "Pulse could not read 2. Tap to try again",
            graphProgressText(p)
        )
        assertTrue(canStartGraphs(p))
    }
}
