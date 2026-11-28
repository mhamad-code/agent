package com.agent.ai.files

import android.content.Context
import com.agent.ai.agent.ProjectSandbox
import com.agent.ai.agent.SandboxException
import com.agent.ai.terminal.LinuxRuntime
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Every file the Files screen and the editor touch. It uses the same sandbox as the agent, so
 * the editor and the agent's tools always see one file system and one set of rules.
 */
object WorkspaceFiles {

    /** Above this the editor asks before opening, because a phone is not a code workstation. */
    const val EDIT_LIMIT_BYTES = 2L * 1024 * 1024

    fun root(context: Context): File = LinuxRuntime.workspace(context)

    fun sandbox(context: Context): ProjectSandbox = ProjectSandbox(root(context))

    fun folderName(context: Context): String = root(context).name.ifBlank { "workspace" }

    data class Entry(
        val path: String,
        val name: String,
        val directory: Boolean,
        val sizeBytes: Long,
    )

    suspend fun children(context: Context, path: String): List<Entry> = withContext(Dispatchers.IO) {
        val sandbox = sandbox(context)
        sandbox.list(path).map { entry ->
            Entry(
                path = if (path == "." || path.isBlank()) entry.name else "$path/${entry.name}",
                name = entry.name,
                directory = entry.directory,
                sizeBytes = entry.sizeBytes,
            )
        }
    }

    data class Document(
        val path: String,
        val text: String,
        val language: String,
        val eol: String,
        val bytes: Long,
        val binary: Boolean,
        val warning: String?,
    )

    /** Reads a file. Binary content is reported instead of shown, never decoded as text. */
    suspend fun read(context: Context, path: String): Document = withContext(Dispatchers.IO) {
        val sandbox = sandbox(context)
        val file = sandbox.resolve(path)
        if (!file.isFile) throw SandboxException("No such file: $path")
        val probe = ByteArray(minOf(file.length(), 8_192L).toInt())
        if (probe.isNotEmpty()) {
            file.inputStream().use { it.read(probe) }
        }
        val binary = probe.any { it == 0.toByte() }
        if (binary) {
            return@withContext Document(
                path = path,
                text = "",
                language = "Binary",
                eol = "\n",
                bytes = file.length(),
                binary = true,
                warning = "Binary files are not editable.",
            )
        }
        if (file.length() > EDIT_LIMIT_BYTES) {
            return@withContext Document(
                path = path,
                text = "",
                language = languageOf(path),
                eol = "\n",
                bytes = file.length(),
                binary = false,
                warning = "This file is ${file.length() / 1024} KB. Open it anyway to edit it.",
            )
        }
        val raw = file.readText()
        Document(
            path = path,
            text = raw,
            language = languageOf(path),
            eol = if (raw.contains("\r\n")) "\r\n" else "\n",
            bytes = file.length(),
            binary = false,
            warning = null,
        )
    }

    /** Writes the buffer back with the line endings the file arrived with. */
    suspend fun save(context: Context, path: String, text: String, eol: String): Long =
        withContext(Dispatchers.IO) {
            val sandbox = sandbox(context)
            val file = sandbox.resolve(path)
            val body = if (eol == "\r\n") text.replace("\r\n", "\n").replace("\n", "\r\n") else text
            file.writeText(body)
            WorkspaceEvents.mark(sandbox.relative(file))
            file.lastModified()
        }

    suspend fun create(context: Context, path: String): Unit = withContext(Dispatchers.IO) {
        val sandbox = sandbox(context)
        val file = sandbox.resolve(path)
        if (file.exists()) throw SandboxException("$path already exists")
        file.parentFile?.mkdirs()
        file.writeText("")
    }

    suspend fun createFolder(context: Context, path: String): Unit = withContext(Dispatchers.IO) {
        val folder = sandbox(context).resolve(path)
        if (folder.exists()) throw SandboxException("$path already exists")
        folder.mkdirs()
    }

    suspend fun rename(context: Context, from: String, to: String) {
        withContext(Dispatchers.IO) {
            val sandbox = sandbox(context)
            val source = sandbox.resolve(from)
            val target = sandbox.resolve(to)
            if (!source.exists()) throw SandboxException("No such file: $from")
            if (target.exists()) throw SandboxException("$to already exists")
            target.parentFile?.mkdirs()
            if (!source.renameTo(target)) {
                // Different volumes cannot be renamed; copy then remove.
                if (source.isDirectory) {
                    source.copyRecursively(target, overwrite = false)
                } else {
                    source.copyTo(target, overwrite = false)
                }
                source.deleteRecursively()
            }
            WorkspaceEvents.mark(sandbox.relative(target))
        }
    }

    /** What a delete removed, so the snackbar's Undo can put it back byte for byte. */
    data class Deleted(val path: String, val bytes: ByteArray?, val directory: Boolean)

    suspend fun delete(context: Context, path: String): Deleted = withContext(Dispatchers.IO) {
        val sandbox = sandbox(context)
        val file = sandbox.resolve(path)
        if (!file.exists()) throw SandboxException("No such file: $path")
        val relative = sandbox.relative(file)
        val snapshot = Deleted(
            path = relative,
            bytes = if (file.isFile) file.readBytes() else null,
            directory = file.isDirectory,
        )
        if (!file.deleteRecursively()) throw SandboxException("$path could not be deleted")
        WorkspaceEvents.mark(relative)
        snapshot
    }

    suspend fun restore(context: Context, deleted: Deleted) {
        withContext(Dispatchers.IO) {
            val sandbox = sandbox(context)
            val file = sandbox.resolve(deleted.path)
            if (deleted.directory) {
                file.mkdirs()
            } else {
                file.parentFile?.mkdirs()
                deleted.bytes?.let { file.writeBytes(it) }
            }
            WorkspaceEvents.mark(deleted.path)
        }
    }

    /** A rough language label for the status bar and the highlighter. */
    fun languageOf(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "py" -> "Python"
        "js", "mjs", "cjs", "jsx" -> "JavaScript"
        "ts", "tsx" -> "TypeScript"
        "html", "htm" -> "HTML"
        "css", "scss" -> "CSS"
        "json" -> "JSON"
        "md", "markdown" -> "Markdown"
        "kt", "kts" -> "Kotlin"
        "java" -> "Java"
        "sh", "bash", "zsh" -> "Shell"
        "yml", "yaml" -> "YAML"
        "xml" -> "XML"
        "toml", "ini", "cfg", "conf" -> "Config"
        "txt", "" -> "Text"
        else -> "Text"
    }
}
