package com.davide.postalibera

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Log tecnico copiabile della suite: in memoria + file privato, mai rete. */
object AppState {
    private var logFile: File? = null
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALY)

    @Synchronized
    fun init(ctx: Context) {
        if (logFile != null) return
        logFile = File(ctx.filesDir, "postalibera-log.txt")
        runCatching {
            if (logFile!!.exists()) {
                logFile!!.readLines().takeLast(300).forEach { lines.addLast(it) }
            }
        }
        addLog("PostaLibera avviata")
    }

    @Synchronized
    fun addLog(message: String) {
        val line = "${fmt.format(Date())}  $message"
        lines.addLast(line)
        while (lines.size > 400) lines.removeFirst()
        runCatching { logFile?.writeText(lines.joinToString("\n")) }
    }

    @Synchronized
    fun logText(): String = if (lines.isEmpty()) "(log vuoto)" else lines.joinToString("\n")

    @Synchronized
    fun clearLog() {
        lines.clear()
        runCatching { logFile?.delete() }
        addLog("Log cancellato")
    }
}
