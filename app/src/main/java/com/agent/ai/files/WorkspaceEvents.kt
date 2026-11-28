package com.agent.ai.files

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which files changed, and when. The agent's tools and the editor both report here, so the
 * Files screen can show its dot and the editor can tell "Changed by agent" from a file the
 * user edited themselves.
 */
object WorkspaceEvents {

    private val _changed = MutableStateFlow<Map<String, Long>>(emptyMap())
    val changed: StateFlow<Map<String, Long>> = _changed.asStateFlow()

    fun mark(relativePath: String) {
        if (relativePath.isBlank() || relativePath == ".") return
        _changed.value = _changed.value + (relativePath to System.currentTimeMillis())
    }

    fun forget(relativePath: String) {
        _changed.value = _changed.value - relativePath
    }

    fun changedAt(relativePath: String): Long? = _changed.value[relativePath]

    fun clear() {
        _changed.value = emptyMap()
    }
}
