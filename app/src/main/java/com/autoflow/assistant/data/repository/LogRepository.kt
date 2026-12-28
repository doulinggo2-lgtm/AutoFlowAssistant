package com.autoflow.assistant.data.repository

import com.autoflow.assistant.data.model.LogEntry
import com.autoflow.assistant.data.model.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LogRepository(private val logFile: File? = null) {

    private val lock = Any()
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun add(level: LogLevel, tag: String, message: String, timestampMs: Long = System.currentTimeMillis()) {
        val entry = LogEntry(timestampMs = timestampMs, level = level, tag = tag, message = message)
        synchronized(lock) {
            val next = (listOf(entry) + _logs.value).take(MAX_IN_MEMORY_LOGS)
            _logs.value = next
            logFile?.let { file ->
                runCatching {
                    file.parentFile?.mkdirs()
                    file.appendText(formatLine(entry) + "\n")
                }
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            _logs.value = emptyList()
            logFile?.let { file ->
                runCatching {
                    if (file.exists()) file.writeText("")
                }
            }
        }
    }

    fun exportAsText(): String {
        val snapshot = synchronized(lock) { _logs.value.reversed() }
        if (snapshot.isEmpty()) return "Chưa có log nào."
        return snapshot.joinToString("\n") { formatLine(it) }
    }

    fun formatLine(entry: LogEntry): String {
        val formatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
        return "[${formatter.format(Date(entry.timestampMs))}] [${entry.level}] [${entry.tag}] ${entry.message}"
    }

    companion object {
        private const val MAX_IN_MEMORY_LOGS = 500
    }
}
