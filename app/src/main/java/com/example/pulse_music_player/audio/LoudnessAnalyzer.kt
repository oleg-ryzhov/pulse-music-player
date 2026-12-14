package com.example.pulse_music_player.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val WAIT_US = 10_000L
private const val MAX_IDLE_ROUNDS = 500
private const val MAX_ANALYZED_US = 10 * 60 * 1_000_000L

/** Decodes a music file and measures how loud it is. */
class LoudnessAnalyzer(context: Context) {
    private val appContext = context.applicationContext

    /** Null when the file cannot be read or is silent. */
    suspend fun loudnessDb(uri: Uri): Double? = withContext(Dispatchers.Default) {
        try {
            decode(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Unreadable or unsupported file. It simply plays without a boost.
            null
        }
    }

    private suspend fun decode(uri: Uri): Double? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(appContext, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(track)

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var meter: LoudnessMeter? = null
            var isFloat = false
            var inputDone = false
            var idle = 0

            while (idle < MAX_IDLE_ROUNDS) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val index = decoder.dequeueInputBuffer(WAIT_US)
                    if (index >= 0) {
                        val buffer = decoder.getInputBuffer(index) ?: return null
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0 || extractor.sampleTime > MAX_ANALYZED_US) {
                            decoder.queueInputBuffer(
                                index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val index = decoder.dequeueOutputBuffer(info, WAIT_US)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val output = decoder.outputFormat
                    val rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = output.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            output.getInteger(MediaFormat.KEY_PCM_ENCODING) ==
                            AudioFormat.ENCODING_PCM_FLOAT
                    // 0.4 seconds of all channels together.
                    meter = meter ?: LoudnessMeter(rate * channels * 2 / 5)
                } else if (index >= 0) {
                    idle = 0
                    val buffer = decoder.getOutputBuffer(index)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        meter?.let { read(buffer, isFloat, it) }
                    }
                    decoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        return meter?.loudnessDb()
                    }
                } else {
                    idle++
                }
            }
            return null // The decoder stopped responding.
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    private fun read(buffer: ByteBuffer, isFloat: Boolean, meter: LoudnessMeter) {
        val data = buffer.slice().order(ByteOrder.nativeOrder())
        if (isFloat) {
            val floats = data.asFloatBuffer()
            while (floats.hasRemaining()) meter.add(floats.get())
        } else {
            val shorts = data.asShortBuffer()
            while (shorts.hasRemaining()) meter.add(shorts.get() / 32768f)
        }
    }
}
