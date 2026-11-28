package com.agent.ai.editor

import android.content.Context
import com.agent.ai.files.WorkspaceFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The open files of the editor. It lives outside the screen, so tabs, undo history and an
 * unsaved buffer survive rotation, leaving the screen and the agent changing a file underneath.
 */
object EditorHub {

    private val _tabs = MutableStateFlow<List<EditorDoc>>(emptyList())
    val tabs: StateFlow<List<EditorDoc>> = _tabs.asStateFlow()

    private val _active = MutableStateFlow<String?>(null)
    val active: StateFlow<String?> = _active.asStateFlow()

    /** Bumped whenever any buffer changes, so Compose can redraw without copying the text. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private var pendingLine: Int? = null

    val activeDoc: EditorDoc?
        get() = _tabs.value.firstOrNull { it.path == _active.value } ?: _tabs.value.firstOrNull()

    fun touch() {
        _revision.value = _revision.value + 1
    }

    fun consumePendingLine(): Int? = pendingLine.also { pendingLine = null }

    /**
     * Opens a file in a tab, or selects it when it is already open. The on-disk text is only
     * read when the tab is new, so unsaved edits are never replaced by a stale read.
     */
    suspend fun open(context: Context, path: String, line: Int? = null): Result<EditorDoc> {
        pendingLine = line
        _tabs.value.firstOrNull { it.path == path }?.let { existing ->
            _active.value = existing.path
            touch()
            return Result.success(existing)
        }
        val result = runCatching { WorkspaceFiles.read(context, path) }
        val document = result.getOrNull() ?: return Result.failure(
            result.exceptionOrNull() ?: IllegalStateException("The file could not be opened")
        )
        val doc = EditorDoc(
            path = path,
            text = document.text,
            language = document.language,
            eol = document.eol,
            binary = document.binary,
        )
        doc.savedAt = System.currentTimeMillis()
        doc.message = document.warning
        _tabs.value = _tabs.value + doc
        _active.value = path
        touch()
        return Result.success(doc)
    }

    fun select(path: String) {
        if (_tabs.value.none { it.path == path }) return
        _active.value = path
        touch()
    }

    fun close(path: String) {
        _tabs.value = _tabs.value.filterNot { it.path == path }
        if (_active.value == path) _active.value = _tabs.value.lastOrNull()?.path
        touch()
    }

    fun closeAll() {
        _tabs.value = emptyList()
        _active.value = null
        touch()
    }

    suspend fun save(context: Context, doc: EditorDoc): Result<Unit> {
        if (doc.binary) return Result.failure(IllegalStateException("Binary files are not editable"))
        return runCatching {
            doc.savedAt = WorkspaceFiles.save(context, doc.path, doc.text, doc.eol)
            doc.markSaved()
            doc.externalChange = null
            doc.message = null
            touch()
        }
    }

    fun edit(doc: EditorDoc, newText: String, selection: Int) {
        if (newText == doc.text) {
            doc.selection = selection
            return
        }
        doc.record()
        doc.text = newText
        doc.selection = selection
        touch()
    }

    /**
     * The agent (or another app) wrote the file while it was open. With no unsaved edits the
     * buffer is replaced; otherwise both versions are kept and the screen asks what to do.
     */
    suspend fun fileChangedOnDisk(context: Context, doc: EditorDoc) {
        val disk = runCatching { WorkspaceFiles.read(context, doc.path) }.getOrNull() ?: return
        if (disk.binary) return
        if (disk.text == doc.savedText) return
        if (!doc.dirty) {
            doc.record()
            doc.text = disk.text
            doc.savedText = disk.text
            doc.savedAt = System.currentTimeMillis()
            doc.externalChange = null
            touch()
        } else if (doc.externalChange != disk.text) {
            doc.externalChange = disk.text
            touch()
        }
    }

    fun keepMine(doc: EditorDoc) {
        doc.externalChange = null
        touch()
    }
}
