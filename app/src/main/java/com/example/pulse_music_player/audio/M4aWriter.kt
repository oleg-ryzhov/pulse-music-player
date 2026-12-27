package com.example.pulse_music_player.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.pulse_music_player.engine.mix.MIX_RATE
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import java.nio.ShortBuffer

private const val BIT_RATE = 256_000

/** Writes stereo sound at the mix's rate to an M4A file. The file is only usable after [finish]. */
class M4aWriter(file: File) : AutoCloseable {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private var muxer: MediaMuxer? = null
    private val events = CodecEvents(codec)
    private val freeInputs = ArrayDeque<Int>()
    private var ended = false
    private var track = -1
    private var frames = 0L

    /** The encoder's buffer that is being filled, and its number. */
    private var room: ShortBuffer? = null
    private var roomIndex = -1
    private var pcm = ShortArray(0)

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
        if (pcm.size < count * 2) pcm = ShortArray(count * 2)
        for (i in 0 until count * 2) {
            pcm[i] = (samples[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()
        }
        var done = 0
        while (done < count) {
            val buffer = room ?: newRoom()
            val now = minOf(count - done, buffer.remaining() / 2)
            buffer.put(pcm, done * 2, now * 2)
            done += now
            // Only full buffers are sent, because each one costs a round trip.
            if (buffer.remaining() < 2) send(buffer)
        }
    }

    private fun newRoom(): ShortBuffer {
        roomIndex = nextInput()
        val buffer = codec.getInputBuffer(roomIndex) ?: throw IOException("No input buffer")
        buffer.clear()
        return buffer.order(ByteOrder.nativeOrder()).asShortBuffer().also { room = it }
    }

    private fun send(buffer: ShortBuffer) {
        val now = buffer.position() / 2
        codec.queueInputBuffer(roomIndex, 0, now * 4, timeUs(), 0)
        room = null
        frames += now
        while (true) handle(events.nextIfReady() ?: break)
    }

    /** Completes the file. */
    fun finish() {
        room?.let(::send)
        codec.queueInputBuffer(nextInput(), 0, 0, timeUs(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        while (!ended) handle(events.next())
        if (track < 0) throw IOException("Nothing was written")
        muxer?.stop()
    }

    private fun timeUs() = frames * 1_000_000 / MIX_RATE

    private fun nextInput(): Int {
        while (freeInputs.isEmpty()) handle(events.next())
        return freeInputs.removeFirst()
    }

    /** Remembers free buffers, and moves finished sound to the file. */
    private fun handle(event: CodecEvent) {
        val muxer = muxer ?: throw IOException("Already closed")
        when (event) {
            is CodecEvent.Input -> freeInputs.addLast(event.index)
            is CodecEvent.Format -> {
                track = muxer.addTrack(event.format)
                muxer.start()
            }
            is CodecEvent.Output -> {
                val info = event.info
                val buffer = codec.getOutputBuffer(event.index)
                val setup = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                if (buffer != null && info.size > 0 && !setup) {
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    muxer.writeSampleData(track, buffer, info)
                }
                codec.releaseOutputBuffer(event.index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) ended = true
            }
            is CodecEvent.Failed -> throw event.error
        }
    }

    override fun close() {
        codec.release()
        events.close()
        // Throws if the file was never completed, which is fine: it is thrown away then.
        runCatching { muxer?.release() }
        muxer = null
    }
}
