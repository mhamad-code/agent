package com.agent.ai.servers

import android.content.Context
import com.agent.ai.files.WorkspaceFiles
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Commands that keep running, such as a dev server, live here instead of hitting the command
 * timeout. Each one has a name, a live log, a detected port and a Stop action.
 */
object BackgroundServers {

    data class Server(
        val id: String,
        val name: String,
        val command: String,
        val port: Int? = null,
        val running: Boolean = true,
        val startedAt: Long = System.currentTimeMillis(),
        val exitCode: Int? = null,
    )

    private val _servers = MutableStateFlow<List<Server>>(emptyList())
    val servers: StateFlow<List<Server>> = _servers.asStateFlow()

    private val _logs = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val logs: StateFlow<Map<String, List<String>>> = _logs.asStateFlow()

    private val processes = mutableMapOf<String, Process>()

    private val portPattern = Regex("""(?:localhost|127\.0\.0\.1|0\.0\.0\.0):(\d{2,5})""")

    /** The first port a server prints, so the browser can open it straight away. */
    fun portFromLine(line: String): Int? =
        portPattern.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: Regex("""\bport\s*:?\s*(\d{2,5})""", RegexOption.IGNORE_CASE)
                .find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()

    fun start(context: Context, name: String, command: String): Result<Server> = runCatching {
        if (command.isBlank()) error("The command is empty")
        if (_servers.value.any { it.name == name && it.running }) {
            error("A server named $name is already running")
        }
        val directory = WorkspaceFiles.root(context)
        val builder = ProcessBuilder("/system/bin/sh", "-c", command)
            .directory(directory)
            .redirectErrorStream(true)
        val process = builder.start()
        val id = "${System.currentTimeMillis()}"
        processes[id] = process
        val server = Server(id = id, name = name, command = command)
        _servers.value = _servers.value + server
        _logs.value = _logs.value + (id to listOf("$ $command"))

        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        append(id, line)
                        if (_servers.value.firstOrNull { it.id == id }?.port == null) {
                            portFromLine(line)?.let { port -> setPort(id, port) }
                        }
                    }
                }
            }
            val code = runCatching { process.waitFor() }.getOrDefault(-1)
            _servers.value = _servers.value.map {
                if (it.id == id) it.copy(running = false, exitCode = code) else it
            }
            processes.remove(id)
            append(id, "(the command ended with code $code)")
            ServerService.update(context)
        }
        reader.name = "server-$name"
        reader.isDaemon = true
        reader.start()
        server
    }

    fun stop(context: Context, id: String) {
        processes.remove(id)?.let { process ->
            runCatching { process.outputStream.close() }
            com.agent.ai.util.Processes.kill(process)
            append(id, "(stopped)")
        }
        _servers.value = _servers.value.map {
            if (it.id == id) it.copy(running = false) else it
        }
        ServerService.update(context)
    }

    fun stopAll(context: Context) {
        processes.keys.toList().forEach { stop(context, it) }
    }

    fun log(id: String): List<String> = _logs.value[id].orEmpty()

    fun byName(name: String): Server? =
        _servers.value.firstOrNull { it.name == name && it.running } ?: _servers.value.lastOrNull { it.name == name }

    fun url(id: String): String? {
        val server = _servers.value.firstOrNull { it.id == id } ?: return null
        return server.port?.let { "http://127.0.0.1:$it/" }
    }

    fun clearFinished() {
        _servers.value = _servers.value.filter { it.running }
    }

    private fun setPort(id: String, port: Int) {
        _servers.value = _servers.value.map { if (it.id == id) it.copy(port = port) else it }
    }

    @Synchronized
    private fun append(id: String, line: String) {
        val current = _logs.value[id].orEmpty()
        _logs.value = _logs.value + (id to (current + line).takeLast(400))
    }

    /** Where the workspace is, so a command's relative paths are explained in the log. */
    fun directoryHint(context: Context): File = WorkspaceFiles.root(context)
}
