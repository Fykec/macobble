package coredevices.coreapp

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import platform.Foundation.NSHomeDirectory
import platform.posix.getpid
import kotlin.concurrent.AtomicInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * Debug aid for the macOS port: a log ring buffer for the on-screen panel, mirrored to
 * ~/Library/Logs/CoreApp/macos.log so it is readable when the app is launched from Finder.
 */
object DebugLogs {
    private const val MAX_LINES = 500
    private const val LOG_FILE = "macos.log"
    private val HEARTBEAT_INTERVAL = 60.seconds

    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pendingWrites = Channel<String>(Channel.UNLIMITED)
    private var writeLoopStarted = false

    private val appActive = AtomicInt(0)
    private val writtenLines = AtomicInt(0)
    private val startedAt = Clock.System.now()

    fun setAppActive(active: Boolean) {
        appActive.value = if (active) 1 else 0
    }

    /** Must be called once before [add]; Koin construction alone should not start background work. */
    fun startWriting() {
        if (writeLoopStarted) return
        writeLoopStarted = true
        val sessionLine = "===== session start ${timestamp()}Z pid=${getpid()} ====="
        println("[DBG] $sessionLine")
        pendingWrites.trySend(sessionLine)
        scope.launch {
            val path = Path("${NSHomeDirectory()}/Library/Logs/CoreApp/$LOG_FILE")
            runCatching {
                path.parent?.let { SystemFileSystem.createDirectories(it) }
                val sink = SystemFileSystem.sink(path, append = true).buffered()
                try {
                    for (line in pendingWrites) {
                        sink.writeString(line)
                        sink.writeString("\n")
                        writtenLines.incrementAndGet()
                        // Flush once the burst is drained instead of on every line.
                        if (pendingWrites.isEmpty) sink.flush()
                    }
                } finally {
                    sink.close()
                }
            }
        }
        // The last heartbeat before a freeze timestamps when the process stopped responding.
        scope.launch {
            var seq = 0
            var previousLines = 0
            while (isActive) {
                delay(HEARTBEAT_INTERVAL)
                seq++
                val total = writtenLines.value
                val rate = total - previousLines
                previousLines = total
                add(
                    "[Heartbeat] seq=$seq uptime=${Clock.System.now() - startedAt} " +
                        "active=${appActive.value == 1} lines=$total rate=$rate/min"
                )
            }
        }
    }

    fun add(message: String) {
        val entry = "${timestamp()}Z $message"
        println("[DBG] $entry")
        pendingWrites.trySend(entry)
        _lines.update { current ->
            if (current.size >= MAX_LINES) current.subList(1, current.size) + entry else current + entry
        }
    }

    fun clear() {
        _lines.value = emptyList()
    }

    private fun timestamp(): String = Clock.System.now().toString().substring(0, 23)
}

class DebugLogWriter : LogWriter() {
    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        DebugLogs.add("${severity.name.first()} $tag: $message")
    }
}
