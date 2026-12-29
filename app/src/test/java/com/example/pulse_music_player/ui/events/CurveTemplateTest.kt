package com.example.pulse_music_player.ui.events

import com.example.pulse_music_player.data.repo.EnergyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurveTemplateTest {
    private val hour = 3_600_000L
    private val minute = 60_000L

    @Test
    fun slowBurnStaysLowUntilThePivot() {
        assertEquals(
            listOf(
                EnergyPoint(0, 70), EnergyPoint(80 * minute - 20_000, 75),
                EnergyPoint(4 * hour - minute, 35), EnergyPoint(4 * hour, 100),
                EnergyPoint(4 * hour + minute, 90), EnergyPoint(5 * hour, 25)
            ),
            CurveTemplate.SLOW_BURN.curve(5 * hour, 4 * hour)
        )
    }

    /** Whatever the event looks like, the editor has to be able to work with the curve. */
    @Test
    fun everyTemplateFitsEveryEvent() {
        for (template in CurveTemplate.entries) for (length in listOf(minute, 9 * minute, 11 * minute, 5 * hour)) {
            for (pivot in listOf(null, 0L, 1_000L, length / 3, length - 1_000, length)) {
                val curve = template.curve(length, pivot)
                val info = "$template $length $pivot $curve"
                assertEquals(info, 0L, curve.first().offsetMs)
                assertEquals(info, length, curve.last().offsetMs)
                assertEquals(info, pivot ?: (length * 3 / 4), curve.single { it.energy == 100 }.offsetMs)
                assertTrue(info, curve.zipWithNext().all { (a, b) -> a.offsetMs < b.offsetMs })
                assertEquals(info, curve, normalizeCurve(curve, length))
            }
        }
    }
}
