package com.example.pulse_music_player

import android.content.Context
import android.net.Uri
import com.example.pulse_music_player.audio.openSong
import com.example.pulse_music_player.engine.mix.MIX_RATE
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** Made-up songs for the tests with the phone's own decoders, and ways to hear them in a file. */

internal fun tone(hz: Int, frame: Int, rate: Int) = 0.3 * sin(2 * PI * hz * frame / rate)

/** One second of silence, then [seconds] of a tone. */
internal fun wav(
    folder: File, name: String, hz: Int, rate: Int, channels: Int, seconds: Int
): File {
    val frames = (seconds + 1) * rate
    val data = ByteBuffer.allocate(44 + frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
    data.put("RIFF".toByteArray()).putInt(36 + frames * channels * 2).put("WAVEfmt ".toByteArray())
    data.putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate)
    data.putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16)
    data.put("data".toByteArray()).putInt(frames * channels * 2)
    for (i in 0 until frames) {
        val value = if (i < rate) 0 else (tone(hz, i, rate) * 32767).toInt()
        repeat(channels) { data.putShort(value.toShort()) }
    }
    return File(folder, name).apply { writeBytes(data.array()) }
}

/** How strongly [hz] sounds in [samples] from [second] on, for a fifth of a second. */
internal fun level(samples: FloatArray, second: Double, hz: Int): Double {
    val from = (second * MIX_RATE).toInt()
    var a = 0.0
    var b = 0.0
    for (i in 0 until MIX_RATE / 5) {
        val value = samples[from + i]
        a += value * sin(2 * PI * hz * i / MIX_RATE)
        b += value * sin(2 * PI * hz * i / MIX_RATE + PI / 2)
    }
    return sqrt(a * a + b * b) / (MIX_RATE / 10)
}

/** The left channel of a whole file. */
internal fun leftSide(context: Context, file: File): FloatArray {
    val parts = ArrayList<FloatArray>()
    openSong(context, Uri.fromFile(file)).use { source ->
        val buffer = FloatArray(2048)
        do {
            val got = source.read(buffer, 1024)
            parts += FloatArray(got) { buffer[it * 2] }
        } while (got == 1024)
    }
    val all = FloatArray(parts.sumOf { it.size })
    var at = 0
    for (part in parts) {
        part.copyInto(all, at)
        at += part.size
    }
    return all
}
