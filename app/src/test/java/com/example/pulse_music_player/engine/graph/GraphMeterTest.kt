package com.example.pulse_music_player.engine.graph

import com.example.pulse_music_player.engine.mix.MIX_RATE
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphMeterTest {
    private val random = Random(1)

    /** Feeds [seconds] of [sound], in pieces that do not line up with the seconds. */
    private fun GraphMeter.play(seconds: Double, sound: (Double) -> Double) {
        val frames = (seconds * MIX_RATE).toInt()
        val piece = FloatArray(1000 * 2)
        var at = 0
        while (at < frames) {
            val count = minOf(1000, frames - at)
            for (i in 0 until count) {
                val value = sound((at + i).toDouble() / MIX_RATE).toFloat()
                piece[2 * i] = value
                piece[2 * i + 1] = value
            }
            add(piece, count)
            at += count
        }
    }

    private fun measure(seconds: Double, sound: (Double) -> Double) =
        GraphMeter().apply { play(seconds, sound) }.finish()

    private fun tone(hz: Double, level: Double) = { t: Double -> level * sin(2 * PI * hz * t) }

    /** Noise that starts loud and fades, [perSecond] times a second. */
    private fun drums(perSecond: Int, level: Double) = { t: Double ->
        level * (random.nextDouble() * 2 - 1) * exp(-(t * perSecond % 1.0) / perSecond * 25)
    }

    private fun ByteArray.values() = map { it.toInt() and 0xFF }

    @Test
    fun theLengthIsRoundedToSeconds() {
        assertEquals(3, measure(3.0, tone(440.0, 0.3)).loudness.size)
        assertEquals(3, measure(3.4, tone(440.0, 0.3)).loudness.size)
        assertEquals(4, measure(3.6, tone(440.0, 0.3)).loudness.size)
        assertEquals(0, measure(0.0, tone(440.0, 0.3)).loudness.size)
        assertEquals(3, measure(2.6, tone(440.0, 0.3)).activity.size)
    }

    @Test
    fun loudnessFollowsTheScale() {
        // A full sine wave has half the power of a full square one: -3 dB. A tenth is -23 dB.
        val loud = measure(3.0, tone(440.0, 1.0)).loudness.values()
        val quiet = measure(3.0, tone(440.0, 0.1)).loudness.values()
        loud.forEach { assertEquals(57 / 60.0 * 255, it.toDouble(), 1.0) }
        quiet.forEach { assertEquals(37 / 60.0 * 255, it.toDouble(), 1.0) }
    }

    @Test
    fun silenceMeasuresNothing() {
        val silent = measure(3.0) { 0.0 }
        assertTrue((silent.loudness + silent.brightness + silent.activity).all { it.toInt() == 0 })
    }

    @Test
    fun highSoundsAreBrighter() {
        val bass = measure(3.0, tone(80.0, 0.3)).brightness.values()[1]
        val voice = measure(3.0, tone(600.0, 0.3)).brightness.values()[1]
        val cymbal = measure(3.0, tone(8000.0, 0.3)).brightness.values()[1]
        assertTrue("$bass $voice $cymbal", bass < voice && voice < cymbal && cymbal > 240)
    }

    @Test
    fun moreBeatsAreMoreActive() {
        val steady = measure(5.0, tone(60.0, 0.5)).activity.values()[2]
        val slow = measure(5.0, drums(1, 0.5)).activity.values()[2]
        val fast = measure(5.0, drums(6, 0.5)).activity.values()[2]
        assertTrue("$steady $slow $fast", steady <= 2 && slow > 8 && fast > slow * 2)
    }

    @Test
    fun aLoudPartAfterAQuietOneIsFoundToTheSecond() {
        val meter = GraphMeter()
        val beat = drums(4, 0.8)
        meter.play(45.0, tone(300.0, 0.05))
        meter.play(40.0) { t -> beat(t) + 0.2 * sin(2 * PI * 110 * t) }
        val measures = meter.finish()

        val graph = energyGraph(measures)
        assertEquals(85, graph.size)
        assertTrue("${graph.toList()}", graph[20] < 40 && graph[70] > 60)
        val moment = suggestMomentMs(measures)!!
        assertTrue("$moment", abs(moment - 45_000) <= 1_000)
    }

    @Test
    fun aQuieterRecordingOfTheSameSongIsNearlyTheSame() {
        fun song(gain: Double) = GraphMeter().apply {
            play(20.0, tone(300.0, 0.1 * gain))
            play(20.0, drums(4, 0.8 * gain))
        }.finish()
        // 8 dB quieter, about the difference between an old and a new release.
        val old = averageEnergy(energyGraph(song(10.0.pow(-8 / 20.0))))!!
        val new = averageEnergy(energyGraph(song(1.0)))!!
        assertTrue("$old $new", abs(old - new) <= 10)
    }
}
