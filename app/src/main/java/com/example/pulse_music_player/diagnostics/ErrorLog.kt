package com.example.pulse_music_player.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.File
import java.io.Reader
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val LOG_NAME = "error-log.txt"
private const val MAX_LOG_BYTES = 200 * 1024
private const val KEPT_LOG_BYTES = 100 * 1024
// Together small enough to be handed to another app, which has a limit of about 1 MB.
private const val MAX_CRASH_CHARS = 40_000
private const val MAX_EXITS_CHARS = 20_000
private const val MAX_TRACE_CHARS = 6_000
private const val EXIT_COUNT = 10

/** Keeps crashes in a file on the phone, so the user can send them. Nothing is sent by itself. */
class ErrorLog(context: Context) {
    private val context = context.applicationContext

    private val file: File get() = File(context.filesDir, LOG_NAME)

    /** Writes each crash down, then lets the handler that was there before deal with it. */
    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                record(error, thread)
            } finally {
                previous?.uncaughtException(thread, error)
            }
        }
    }

    /** Writes down a crash, or an error the app recovered from. Never throws. */
    fun record(error: Throwable) = record(error, Thread.currentThread())

    @Synchronized
    private fun record(error: Throwable, thread: Thread) {
        try {
            val time = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            appendBounded(file, formatCrash(time, thread.name, error.stackTraceToString()))
        } catch (e: Throwable) {
            // Losing the note must not make things worse.
        }
    }

    /** Everything worth sending, as plain text. */
    suspend fun report(): String = withContext(Dispatchers.IO) {
        formatReport(
            header = safely("Device details could not be read.") { header() },
            exits = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                safely("Exit reasons could not be read.") { exits() }
            } else {
                null
            },
            crashes = safely("The saved crashes could not be read.") {
                if (file.exists()) file.readText() else ""
            }
        )
    }

    private fun header(): String {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        return "Pulse ${version ?: "?"}\n" +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "${Build.MANUFACTURER} ${Build.MODEL}"
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun exits(): String {
        val manager = context.getSystemService(ActivityManager::class.java)
        return manager.getHistoricalProcessExitReasons(context.packageName, 0, EXIT_COUNT)
            .joinToString("\n") { info ->
                val time = Instant.ofEpochMilli(info.timestamp).atZone(ZoneId.systemDefault())
                    .toLocalDateTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                val line = "$time ${exitReasonName(info.reason)}, importance ${info.importance}" +
                    info.description?.let { ": $it" }.orEmpty()
                if (info.reason != ApplicationExitInfo.REASON_ANR) return@joinToString line
                val trace = safely("The trace could not be read.") {
                    info.traceInputStream?.bufferedReader()?.use { readFirst(it, MAX_TRACE_CHARS) }.orEmpty()
                }
                "$line\n$trace"
            }
    }

    /** A report with a gap is better than no report. */
    private inline fun safely(otherwise: String, read: () -> String): String = try {
        read()
    } catch (e: Throwable) {
        otherwise
    }
}

internal fun formatCrash(time: String, thread: String, stackTrace: String): String =
    "$time, thread $thread\n${stackTrace.trimEnd()}\n\n"

/** Adds [entry] to the file, first cutting an overgrown file down to its newest part. */
internal fun appendBounded(
    file: File,
    entry: String,
    maxBytes: Int = MAX_LOG_BYTES,
    keptBytes: Int = KEPT_LOG_BYTES
) {
    if (file.length() > maxBytes) file.writeBytes(lastBytes(file.readBytes(), keptBytes))
    file.appendText(entry)
}

/** The end of UTF-8 text, at most [count] bytes, not starting in the middle of a character. */
internal fun lastBytes(bytes: ByteArray, count: Int): ByteArray {
    var start = (bytes.size - count).coerceAtLeast(0)
    while (start < bytes.size && bytes[start].toInt() and 0xC0 == 0x80) start++
    return bytes.copyOfRange(start, bytes.size)
}

/** The end of [text], at most [count] characters, without splitting a two-part character. */
internal fun lastChars(text: String, count: Int): String {
    val end = text.takeLast(count)
    return if (end.firstOrNull()?.isLowSurrogate() == true) end.drop(1) else end
}

/** At most [count] characters from the start, without reading the rest. */
internal fun readFirst(reader: Reader, count: Int): String {
    val buffer = CharArray(count)
    var filled = 0
    while (filled < count) {
        val read = reader.read(buffer, filled, count - filled)
        if (read < 0) break
        filled += read
    }
    return String(buffer, 0, filled)
}

/** [exits] is null on phones that do not keep them. */
internal fun formatReport(header: String, exits: String?, crashes: String): String = buildString {
    append(header).append('\n')
    if (exits != null) {
        append("\nRecent exits:\n").append(exits.ifBlank { "None recorded." }.take(MAX_EXITS_CHARS)).append('\n')
    }
    append("\nSaved errors:\n")
    append(if (crashes.isBlank()) "No errors recorded." else lastChars(crashes, MAX_CRASH_CHARS))
}

internal fun exitReasonName(reason: Int): String = when (reason) {
    ApplicationExitInfo.REASON_EXIT_SELF -> "closed itself"
    ApplicationExitInfo.REASON_SIGNALED -> "killed by a signal"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
    ApplicationExitInfo.REASON_CRASH -> "crash"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
    ApplicationExitInfo.REASON_ANR -> "not responding"
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission changed"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "used too many resources"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "closed by the user"
    ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
    ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "something it needed stopped"
    ApplicationExitInfo.REASON_OTHER -> "other"
    ApplicationExitInfo.REASON_FREEZER -> "frozen in the background"
    ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "app changed"
    ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "app updated"
    else -> "unknown ($reason)"
}
