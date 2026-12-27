package com.example.pulse_music_player.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.pulse_music_player.engine.mix.PcmSource
import com.example.pulse_music_player.engine.mix.foldToStereo
import com.example.pulse_music_player.engine.mix.resampled
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val WAIT_US = 10_000L
private const val MAX_IDLE_ROUNDS = 500

/** Opens a song from its beginning, as stereo at the mix's rate. Throws if it cannot be read. */
fun openSong(context: Context, uri: Uri): PcmSource {
    val decoder = SongDecoder(context, uri)
    return resampled(decoder, decoder.rate)
}

/** Decodes a music file bit by bit. Blocks while it works, so never use it on the main thread. */
private class SongDecoder(context: Context, uri: Uri) : PcmSource {
    private val extractor = MediaExtractor()
    private var codec: MediaCodec? = null
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var ended = false

    private var channels = 0
    private var encoding = AudioFormat.ENCODING_PCM_16BIT
    private var started = false

    /** Decoded samples not handed out yet, with all their channels. */
    private var samples = FloatArray(0)
    private var sampleFrames = 0
    private var nextFrame = 0

    var rate = 0
        private set

    init {
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw IOException("No sound in the file")
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            // The real rate is only known once decoding has begun.
            decodeMore()
            if (rate <= 0) throw IOException("The file has no sound")
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    override fun read(out: FloatArray, frames: Int): Int {
        var done = 0
        while (done < frames) {
            if (nextFrame == sampleFrames) {
                if (ended) break
                decodeMore()
                continue
            }
            foldToStereo(samples, nextFrame++, channels, out, done * 2)
            done++
        }
        return done
    }

    /** Fills [samples] with the next piece, or sets [ended]. */
    private fun decodeMore() {
        val decoder = codec ?: throw IOException("Already closed")
        sampleFrames = 0
        nextFrame = 0
        var idle = 0
        while (idle < MAX_IDLE_ROUNDS) {
            val fed = feed(decoder)
            // Only wait for output when there was no room for input.
            val index = decoder.dequeueOutputBuffer(info, if (fed) 0 else WAIT_US)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                useFormat(decoder.outputFormat)
            } else if (index >= 0) {
                idle = 0
                val buffer = decoder.getOutputBuffer(index)
                if (buffer != null && info.size > 0) {
                    if (rate == 0) useFormat(decoder.outputFormat)
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    copy(buffer)
                }
                decoder.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                    ended = true
                    return
                }
                if (sampleFrames > 0) return
            } else if (!fed) {
                idle++
            }
        }
        throw IOException("The decoder stopped responding")
    }

    /** False when there was nothing to feed, or no room for it. */
    private fun feed(decoder: MediaCodec): Boolean {
        if (inputDone) return false
        val index = decoder.dequeueInputBuffer(0)
        if (index < 0) return false
        val buffer = decoder.getInputBuffer(index) ?: throw IOException("No input buffer")
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0) {
            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            inputDone = true
        } else {
            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
            extractor.advance()
        }
        return true
    }

    private fun useFormat(format: MediaFormat) {
        val newRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        // Some decoders correct the rate before the first sound. After that it must not change.
        if (started && newRate != rate) throw IOException("The sample rate changes mid-song")
        rate = newRate
        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
    }

    private fun copy(buffer: ByteBuffer) {
        val data = buffer.slice().order(ByteOrder.nativeOrder())
        val count = data.remaining() / when (encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> throw IOException("Unknown sample format $encoding")
        }
        if (samples.size < count) samples = FloatArray(count)
        when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> data.asFloatBuffer().get(samples, 0, count)
            AudioFormat.ENCODING_PCM_32BIT -> {
                val ints = data.asIntBuffer()
                for (i in 0 until count) samples[i] = ints.get(i) / 2147483648f
            }
            // Three bytes, lowest first. The highest one carries the sign.
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> for (i in 0 until count) {
                val at = i * 3
                val low = (data.get(at).toInt() and 0xFF) or
                    ((data.get(at + 1).toInt() and 0xFF) shl 8)
                samples[i] = ((data.get(at + 2).toInt() shl 16) or low) / 8388608f
            }
            else -> {
                val shorts = data.asShortBuffer()
                for (i in 0 until count) samples[i] = shorts.get(i) / 32768f
            }
        }
        started = true
        sampleFrames = count / channels
    }

    override fun close() {
        codec?.release()
        codec = null
        extractor.release()
    }
}
