package com.example.pulse_music_player

import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pulse_music_player.data.db.Event
import com.example.pulse_music_player.data.db.Pivot
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.mix.EventMix
import com.example.pulse_music_player.data.mix.EventMixState
import com.example.pulse_music_player.data.repo.EventDetails
import com.example.pulse_music_player.data.repo.EventMusic
import com.example.pulse_music_player.engine.PlannedTrack
import com.example.pulse_music_player.engine.SongShape
import com.example.pulse_music_player.playback.LiveEvent
import com.example.pulse_music_player.playback.PlayerController
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Makes the mix of a small event with the app's own mixer and service, and plays it by the clock. */
@RunWith(AndroidJUnit4::class)
class EventMixerTest {
    private val tests = InstrumentationRegistry.getInstrumentation()
    private val context = tests.targetContext
    private val container = (context.applicationContext as PulseApp).container
    private val mixer = container.eventMixer
    private val folder = File(context.cacheDir, "event-mixer-test")

    /** Far from the ids of real events, whose mixes must not be touched. */
    private val eventId = 9_000_000_001L

    @Before
    fun setUp() {
        folder.mkdirs()
        // Android lets only an app that can be seen start a service like the mixer's.
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        context.startActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        tests.waitForIdleSync()
        SystemClock.sleep(1_500)
    }

    @After
    fun tearDown() {
        main { container.eventConductor.stop() }
        runBlocking { mixer.delete(eventId).join() }
        shell("input keyevent KEYCODE_WAKEUP")
        folder.deleteRecursively()
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(
            tests.uiAutomation.executeShellCommand(command)
        ).bufferedReader().readText()

    private fun <T> main(block: () -> T): T {
        var result: Result<T>? = null
        tests.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun track(id: Long, hz: Int, seconds: Int): Track {
        val file = wav(folder, "$hz.wav", hz, 44_100, 2, seconds)
        return Track(
            id = id, mediaStoreId = 9_000_000_000 + id, uri = Uri.fromFile(file).toString(),
            fileTitle = "Song $hz", durationMs = (seconds + 1) * 1_000L
        )
    }

    /** Three songs. The second starts 5 seconds inside, and its second 15 is on the Pivot at 20. */
    private fun music(seconds: Int = 20): EventMusic {
        val tracks = listOf(track(1, 440, seconds), track(2, 880, seconds), track(3, 1320, seconds))
        val event = Event(eventId, "Test evening", null, 32_000, null, 0)
        return EventMusic(
            EventDetails(event, emptyList(), Pivot(eventId, 20_000), emptyList()),
            tracks.associateBy { it.id },
            // The others were never measured, so the mixer has to listen to them first.
            mapOf(1L to SongShape(1_000, IntArray(seconds + 1), 1_000, (seconds + 1) * 1_000L, -13.5))
        )
    }

    private val plan = listOf(
        PlannedTrack(1, 0, 10_000, 50, songStartMs = 1_000),
        PlannedTrack(2, 10_000, 12_000, 50, songStartMs = 5_000, overlapMs = 2_000),
        PlannedTrack(3, 22_000, 10_000, 50, songStartMs = 1_000, overlapMs = 2_000)
    )

    private fun make(music: EventMusic): EventMix {
        main { mixer.start(music, plan) }
        val state = runBlocking {
            withTimeout(60_000) { mixer.state.first { it !is EventMixState.Working } }
        }
        assertEquals(EventMixState.Idle, state)
        return runBlocking { mixer.find(eventId) }!!
    }

    @Test
    fun everySongIsInTheFileAtItsPlannedTime() {
        val mix = make(music())
        assertTrue(mix.isMadeFrom(plan, 20_000))
        assertEquals(32_000L, mix.lengthMs)
        val sound = leftSide(context, mix.file)
        assertEquals(32.0, sound.size / 44_100.0, 0.2)
        val tones = listOf(440, 880, 1320)
        listOf(0.5 to 0, 9.5 to 0, 12.5 to 1, 20.0 to 1, 21.5 to 1, 24.5 to 2).forEach { (at, song) ->
            val heard = tones.map { level(sound, at, it) }
            tones.indices.forEach {
                assertTrue("at $at: $heard", if (it == song) heard[it] > 0.15 else heard[it] < 0.03)
            }
        }
    }

    @Test
    fun goesOnWithTheScreenOffAndCanBeCancelled() {
        val music = music(seconds = 120)
        val long = listOf(1L, 2L, 3L).mapIndexed { index, id ->
            PlannedTrack(id, index * 110_000L, 110_000, 50, 1_000, if (index == 0) 0 else 4_000)
        }
        main { mixer.start(music, long) }
        SystemClock.sleep(1_000)
        assertTrue(mixer.state.value is EventMixState.Working)
        val service = shell("dumpsys activity services com.example.pulse_music_player/.data.mix.MixService")
        assertTrue(service, service.contains("isForeground=true"))
        shell("input keyevent KEYCODE_SLEEP")
        val before = mixer.state.value as EventMixState.Working
        runBlocking {
            withTimeout(60_000) {
                mixer.state.first { it is EventMixState.Working && !it.checking && it.share > 0.05f }
            }
        }
        assertTrue("$before", before.share <= 1f)
        main { mixer.cancel() }
        runBlocking { withTimeout(10_000) { mixer.state.first { it == EventMixState.Idle } } }
        assertNull(runBlocking { mixer.find(eventId) })
        SystemClock.sleep(1_000)
        val after = shell("dumpsys activity services com.example.pulse_music_player/.data.mix.MixService")
        assertTrue(after, !after.contains("isForeground=true"))
    }

    private fun snapshot(): PlayerController.Snapshot? = main { container.playerController.snapshot() }

    /** Waits until the player is within [allowedMs] of the clock. Position 0 is at [zeroMs]. */
    private fun waitForPlace(zeroMs: Long, index: Int, allowedMs: Long, what: String) {
        val until = SystemClock.elapsedRealtime() + 10_000
        var off = "nothing played"
        while (SystemClock.elapsedRealtime() < until) {
            snapshot()?.let {
                val late = System.currentTimeMillis() - zeroMs - it.positionMs
                off = "song ${it.index}, $late ms late, playing ${it.playing}"
                if (it.playing && it.index == index && abs(late) <= allowedMs) return
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("$what: $off")
    }

    private fun start(live: LiveEvent) = main {
        container.eventConductor.start(live) { emptyList() }
    }

    @Test
    fun theMixFollowsTheClock() {
        val music = music()
        val mix = make(music)
        val anchor = System.currentTimeMillis() - 4_000
        start(LiveEvent(eventId, anchor, mix.lengthMs, 20_000, music.tracks, plan, mix = mix))
        waitForPlace(anchor, 0, 1_500, "joining late")

        main { container.playerController.togglePlayPause() }
        SystemClock.sleep(4_000)
        assertTrue(container.eventConductor.state.value!!.paused)
        main { container.playerController.togglePlayPause() }
        waitForPlace(anchor, 0, 1_500, "after a pause")

        main { container.playerController.seekTo(1_000) }
        SystemClock.sleep(1_000)
        waitForPlace(anchor, 0, 1_500, "after a jump")
        main { container.eventConductor.skip() }
        waitForPlace(anchor, 0, 1_500, "skipping does nothing")

        main { container.eventConductor.stop() }
        SystemClock.sleep(500)
        assertEquals(0, snapshot()!!.ids.size)
    }

    @Test
    fun aBrokenMixIsReplacedByTheSongs() {
        val music = music()
        val mix = make(music)
        mix.file.writeText("not music")
        val anchor = System.currentTimeMillis() - 11_000
        start(LiveEvent(eventId, anchor, mix.lengthMs, 20_000, music.tracks, plan, mix = mix))
        // Song 2 begins at 10 s, and its positions count from the planned part.
        waitForPlace(anchor + 10_000, 1, 1_500, "song by song")
        assertNotNull(container.eventConductor.state.value)
        assertNull(container.eventConductor.state.value!!.mix)
    }
}
