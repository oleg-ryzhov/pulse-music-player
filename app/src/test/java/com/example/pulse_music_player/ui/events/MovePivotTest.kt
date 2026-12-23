package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.db.Pivot
import org.junit.Assert.assertEquals
import org.junit.Test

class MovePivotTest {
    private val hour = 3_600_000L
    private val pivot = Pivot(eventId = 1, atOffsetMs = 30 * 60_000L)

    @Test
    fun staysInsideTheEventAndShrinksTheBuildUp() {
        assertEquals(59 * 60_000L, movePivot(pivot, 2 * hour, hour, 480_000).atOffsetMs)
        val early = movePivot(pivot, 2 * 60_000L, hour, 480_000)
        assertEquals(120_000L, early.buildUpMs)
        assertEquals(480_000L, movePivot(early, 40 * 60_000L, hour, 480_000).buildUpMs)
    }
}
