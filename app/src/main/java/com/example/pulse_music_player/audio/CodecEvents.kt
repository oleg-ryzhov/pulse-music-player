package com.example.pulse_music_player.audio

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private const val PATIENCE_SECONDS = 5L

/** One message from Android's decoder or encoder. */
internal sealed interface CodecEvent {
    /** The input buffer [index] is free. */
    class Input(val index: Int) : CodecEvent
    class Output(val index: Int, val info: MediaCodec.BufferInfo) : CodecEvent
    class Format(val format: MediaFormat) : CodecEvent
    class Failed(val error: Exception) : CodecEvent
}

/**
 * What a codec has to say, in order. Asking the codec instead means waiting for either input or
 * output, and while Pulse waits for the wrong one, nothing happens: that made decoding many
 * times slower. Create this before the codec is configured, and close it after its release.
 */
internal class CodecEvents(codec: MediaCodec) : AutoCloseable {
    private val events = LinkedBlockingQueue<CodecEvent>()
    private val thread = HandlerThread("codec-events").apply { start() }

    init {
        codec.setCallback(
            object : MediaCodec.Callback() {
                override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
                    events.put(CodecEvent.Input(index))
                }

                override fun onOutputBufferAvailable(
                    codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo
                ) {
                    events.put(CodecEvent.Output(index, info))
                }

                override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                    events.put(CodecEvent.Format(format))
                }

                override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                    events.put(CodecEvent.Failed(e))
                }
            },
            Handler(thread.looper)
        )
    }

    /** Waits for the next event. Throws when the codec failed or says nothing any more. */
    fun next(): CodecEvent = checked(events.poll(PATIENCE_SECONDS, TimeUnit.SECONDS))
        ?: throw IOException("The codec stopped responding")

    /** The next event, or null when there is none yet. */
    fun nextIfReady(): CodecEvent? = checked(events.poll())

    private fun checked(event: CodecEvent?): CodecEvent? {
        if (event is CodecEvent.Failed) throw event.error
        return event
    }

    override fun close() {
        thread.quit()
    }
}
