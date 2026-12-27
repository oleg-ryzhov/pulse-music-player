package com.example.pulse_music_player.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.pulse_music_player.engine.mix.MIX_RATE
import java.io.File
import java.io.IOException
import java.nio.ByteOrder

private const val BIT_RATE = 256_000
private const val WAIT_US = 10_000L
private const val MAX_IDLE_ROUNDS = 500

/** Writes stereo sound at the mix's rate to an M4A file. The file is only usable after [finish]. */
class M4aWriter(file: File) : AutoCloseable {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private var muxer: MediaMuxer? = null
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var frames = 0L

    init {
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, MIX_RATE, 2)
            format.setInteger(
                MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC
            )
            format.setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            // Bigger pieces: every piece costs a round trip to the encoder.
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    fun write(samples: FloatArray, count: Int) {
        var done = 0
        while (done < count) {
            val index = nextInput()
            val buffer = codec.getInputBuffer(index) ?: throw IOException("No input buffer")
            buffer.clear()
            val shorts = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
            val now = minOf(count - done, shorts.remaining() / 2)
            for (i in done * 2 until (done + now) * 2) {
                shorts.put((samples[i].coerceIn(-1f, 1f) * 32767).toInt().toShort())
            }
            codec.queueInputBuffer(index, 0, now * 4, timeUs(), 0)
            frames += now
            done += now
            drain(0)
        }
    }

    /** Completes the file. */
    fun finish() {
        codec.queueInputBuffer(nextInput(), 0, 0, timeUs(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        var idle = 0
        while (true) {
            when (drain(WAIT_US)) {
                Drained.END -> break
                Drained.SOME -> idle = 0
                Drained.NOTHING -> if (++idle > MAX_IDLE_ROUNDS) stuck()
            }
        }
        if (track < 0) throw IOException("Nothing was written")
        muxer?.stop()
    }

    private fun timeUs() = frames * 1_000_000 / MIX_RATE

    private fun nextInput(): Int {
        repeat(MAX_IDLE_ROUNDS) {
            val index = codec.dequeueInputBuffer(WAIT_US)
            if (index >= 0) return index
            drain(0)
        }
        stuck()
    }

    private fun stuck(): Nothing = throw IOException("The encoder stopped responding")

    private enum class Drained { NOTHING, SOME, END }

    /** Moves everything that is ready from the encoder to the file. */
    private fun drain(waitUs: Long): Drained {
        val muxer = muxer ?: throw IOException("Already closed")
        var result = Drained.NOTHING
        while (true) {
            val index = codec.dequeueOutputBuffer(info, waitUs)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.outputFormat)
                muxer.start()
            } else if (index >= 0) {
                val buffer = codec.getOutputBuffer(index)
                val setup = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                if (buffer != null && info.size > 0 && !setup) {
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    muxer.writeSampleData(track, buffer, info)
                }
                codec.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return Drained.END
            } else {
                return result
            }
            result = Drained.SOME
        }
    }

    override fun close() {
        codec.release()
        // Throws if the file was never completed, which is fine: it is thrown away then.
        runCatching { muxer?.release() }
        muxer = null
    }
}
