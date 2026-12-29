package com.example.pulse_music_player

import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pulse_music_player.audio.M4aWriter
import com.example.pulse_music_player.data.db.Track
import com.example.pulse_music_player.data.mix.MixState
import com.example.pulse_music_player.data.mix.TestMixer
import com.example.pulse_music_player.engine.mix.MIX_RATE
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Makes real mixes with the phone's own decoders and encoder. */
@RunWith(AndroidJUnit4::class)
class TestMixerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "mixer-test")
    private val errors = mutableListOf<Throwable>()
    private val mixer = TestMixer(context) { errors += it }

    @Before
    fun setUp() {
        folder.mkdirs()
    }

    @After
    fun tearDown() {
        mixer.cancel()
        folder.deleteRecursively()
        File(context.noBackupFilesDir, "mixes").deleteRecursively()
    }

    private fun m4a(name: String, hz: Int, seconds: Int): File {
        val file = File(folder, name)
        val samples = FloatArray(MIX_RATE * 2)
        M4aWriter(file).use { writer ->
            repeat(seconds) { second ->
                for (i in 0 until MIX_RATE) {
                    val value = tone(hz, second * MIX_RATE + i, MIX_RATE).toFloat()
                    samples[i * 2] = value
                    samples[i * 2 + 1] = value
                }
                writer.write(samples, MIX_RATE)
            }
            writer.finish()
        }
        return file
    }

    private fun track(file: File) = Track(
        mediaStoreId = file.name.hashCode().toLong(), uri = Uri.fromFile(file).toString(),
        fileTitle = file.name, durationMs = 0
    )

    private fun result(): MixState = runBlocking {
        withTimeout(60_000) {
            mixer.state.first { it is MixState.Done || it is MixState.Failed || it == MixState.Idle }
        }
    }

    @Test
    fun joinsSongsOfDifferentFormats() {
        val songs = listOf(
            wav(folder, "a.wav", 440, 48_000, 2, 8), wav(folder, "b.wav", 880, 22_050, 1, 8), m4a("c.m4a", 1320, 8)
        )
        mixer.start(songs.map(::track))
        val state = result()
        assertTrue("$state $errors", state is MixState.Done)
        val mix = (state as MixState.Done).mix

        // Three times 8 seconds, with two overlaps of a third of a song.
        assertEquals(18_667.0, mix.lengthMs.toDouble(), 200.0)
        assertEquals(listOf("a.wav", "b.wav", "c.m4a"), mix.titles)
        assertEquals(5_333.0, mix.joinsMs[0].toDouble(), 100.0)

        val copy = File(folder, "copy.m4a")
        assertTrue(runBlocking { mixer.saveCopy(Uri.fromFile(copy)) })
        assertTrue(copy.readBytes().contentEquals(mix.file.readBytes()))

        val left = leftSide(context, mix.file)
        assertEquals(18.67, left.size.toDouble() / MIX_RATE, 0.3)

        val tones = listOf(440, 880, 1320)
        fun levels(second: Double) = tones.map { level(left, second, it) }
        // Each song alone in its middle, with no silence at the start.
        listOf(0.2 to 0, 3.0 to 0, 9.0 to 1, 16.0 to 2).forEach { (second, song) ->
            val heard = levels(second)
            tones.indices.forEach {
                assertTrue("at $second: $heard", if (it == song) heard[it] > 0.15 else heard[it] < 0.02)
            }
        }
        // Both songs in the middle of the first join.
        val join = levels(6.6)
        assertTrue("$join", join[0] > 0.1 && join[1] > 0.1 && join[2] < 0.02)
    }

    /** Not a check of the speed, which depends on the device. It is written to the log. */
    @Test
    fun logsHowLongAMixTakes() {
        val song = track(m4a("long.m4a", 440, 60))
        mixer.start(listOf(song, song, song))
        val state = runBlocking {
            withTimeout(300_000) {
                mixer.state.first { it is MixState.Done || it is MixState.Failed }
            }
        }
        assertTrue("$state $errors", state is MixState.Done)
        val mix = (state as MixState.Done).mix
        Log.i("MixSpeed", "${mix.lengthMs} ms of sound made in ${mix.workMs} ms")
    }

    @Test
    fun namesTheSongItCannotRead() {
        val broken = File(folder, "broken.mp3").apply { writeText("not music") }
        mixer.start(listOf(track(wav(folder, "a.wav", 440, 44_100, 2, 3)), track(broken)))
        assertEquals(MixState.Failed("broken.mp3"), result())
    }

    @Test
    fun cancelLeavesNothingBehind() {
        val song = track(wav(folder, "a.wav", 440, 48_000, 2, 60))
        mixer.start(listOf(song, song, song))
        runBlocking { withTimeout(60_000) { mixer.state.first { it is MixState.Mixing } } }
        mixer.cancel()
        assertEquals(MixState.Idle, result())
        assertFalse(File(context.noBackupFilesDir, "mixes").listFiles().orEmpty().any { it.length() > 0 })
    }
}
