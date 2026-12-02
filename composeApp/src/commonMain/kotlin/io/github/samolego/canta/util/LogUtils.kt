package io.github.samolego.canta.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Forwards a log line to the platform log (logcat). */
internal expect fun platformLog(level: LogUtils.LogLevel, tag: String, message: String, throwable: Throwable?)

/**
 * In-app log shown on the logs page, mirrored to the platform log. Keeps the
 * latest [BoundedLogBuffer] entries, so verbose operations can't exhaust memory.
 */
object LogUtils {
    private val buffer = BoundedLogBuffer()
    private var entries by mutableStateOf<List<LogEntry>>(emptyList())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // One pending notification avoids an unbounded coroutine queue during verbose operations.
    private val updates = Channel<Unit>(Channel.CONFLATED)

    private val TIME_FORMAT = LocalTime.Format {
        hour(); char(':'); minute(); char(':'); second(); char('.'); secondFraction(3)
    }

    init {
        scope.launch {
            for (signal in updates) entries = buffer.snapshot().map {
                LogEntry(LogLevel.entries[it.level], it.tag, it.message, it.timestamp)
            }
        }
    }

    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)

    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)

    fun w(tag: String, message: String) = log(LogLevel.WARNING, tag, message)

    /** The in-app log shows [throwable]'s message; the platform log gets its stack trace. */
    fun e(tag: String, message: String, throwable: Throwable? = null) =
        log(LogLevel.ERROR, tag, message + (throwable?.message?.let { "\n$it" } ?: ""), throwable)

    private fun log(level: LogLevel, tag: String, message: String, throwable: Throwable? = null) {
        val entry = buffer.append(level.ordinal, tag, message, currentTimeMillis())
        platformLog(level, entry.tag, entry.message, throwable)
        updates.trySend(Unit)
    }

    fun getLogs(): List<LogEntry> = entries

    data class LogEntry(
        val level: LogLevel,
        val tag: String,
        val message: String,
        val timestamp: Long,
    ) {
        /** Local wall-clock time, e.g. `13:07:57.528`. */
        fun getFormattedTime(): String =
            TIME_FORMAT.format(
                Instant.fromEpochMilliseconds(timestamp).toLocalDateTime(TimeZone.currentSystemDefault()).time
            )

        /** The line shown on the logs page and copied to the clipboard. */
        fun format(): String = "[${getFormattedTime()}] $level $tag: $message"
    }

    enum class LogLevel(val color: Color) {
        DEBUG(Color.Gray),
        INFO(Color.Green),
        WARNING(Color.Yellow),
        ERROR(Color.Red)
    }
}
