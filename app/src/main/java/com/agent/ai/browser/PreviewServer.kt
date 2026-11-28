package com.agent.ai.browser

import android.content.Context
import com.agent.ai.files.WorkspaceFiles
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A tiny static server for the project folder, so plain HTML, CSS and JavaScript can be seen
 * without a Linux environment. It binds to loopback only and serves nothing outside the
 * project folder, including through `..` or an encoded slash.
 */
object PreviewServer {

    data class Status(val running: Boolean = false, val port: Int? = null, val root: String = "")

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private var socket: ServerSocket? = null
    private var worker: Thread? = null

    fun url(): String? = _status.value.port?.let { "http://127.0.0.1:$it/" }

    @Synchronized
    fun start(context: Context): Result<Int> {
        _status.value.port?.let { return Result.success(it) }
        return runCatching {
            val root = WorkspaceFiles.root(context).canonicalFile
            val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
            socket = server
            _status.value = Status(running = true, port = server.localPort, root = root.absolutePath)
            worker = Thread {
                while (!server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    Thread { handle(client, root) }.apply { isDaemon = true }.start()
                }
            }.apply {
                name = "preview-server"
                isDaemon = true
                start()
            }
            server.localPort
        }.onFailure { failure ->
            socket = null
            _status.value = Status()
            return Result.failure(failure)
        }
    }

    @Synchronized
    fun stop() {
        runCatching { socket?.close() }
        socket = null
        worker = null
        _status.value = Status()
    }

    private fun handle(client: Socket, root: File) {
        client.use { connection ->
            val input = connection.getInputStream().bufferedReader(Charsets.UTF_8)
            val request = input.readLine().orEmpty()
            // The remaining headers are not needed, but they must be read before the socket closes.
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
            }
            val parts = request.split(" ")
            val rawPath = parts.getOrNull(1).orEmpty().substringBefore('?').substringBefore('#')
            val decoded = runCatching {
                java.net.URLDecoder.decode(rawPath, "UTF-8")
            }.getOrDefault("/")
            val relative = decoded.trimStart('/').ifBlank { "index.html" }
            val target = runCatching { File(root, relative).canonicalFile }.getOrNull()
            val output = BufferedOutputStream(connection.getOutputStream())
            if (target == null || !target.path.startsWith(root.path)) {
                respond(output, 403, "text/plain", "Outside the project folder".toByteArray())
                return
            }
            if (target.isDirectory) {
                val index = File(target, "index.html")
                if (index.isFile) {
                    respond(output, 200, typeOf(index.name), index.readBytes())
                } else {
                    respond(output, 200, "text/html", listing(target, root).toByteArray())
                }
                return
            }
            if (!target.isFile) {
                respond(output, 404, "text/html", notFound(relative).toByteArray())
                return
            }
            respond(output, 200, typeOf(target.name), target.readBytes())
        }
    }

    private fun respond(out: OutputStream, code: Int, type: String, body: ByteArray) {
        val header = buildString {
            append("HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\n")
            append("Content-Type: $type; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            // A local preview must never be cached by the WebView.
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray())
        out.write(body)
        out.flush()
    }

    private fun listing(dir: File, root: File): String {
        val items = dir.listFiles()?.sortedBy { it.name }.orEmpty().joinToString("") { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            val suffix = if (file.isDirectory) "/" else ""
            "<li><a href=\"/$path$suffix\">${file.name}$suffix</a></li>"
        }
        return "<!doctype html><meta name=viewport content=\"width=device-width\"><h1>${dir.name}</h1><ul>$items</ul>"
    }

    private fun notFound(path: String): String =
        "<!doctype html><meta name=viewport content=\"width=device-width\">" +
            "<body style=\"font-family:sans-serif;padding:24px\"><h1>Not found</h1><p>$path</p></body>"

    private fun typeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js", "mjs" -> "text/javascript"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "txt", "md" -> "text/plain"
        else -> "application/octet-stream"
    }
}
