package com.agent.ai.editor

/** One open file in the editor: its buffer, its undo history and the saved text to diff against. */
class EditorDoc(
    val path: String,
    var text: String,
    val language: String,
    var eol: String,
    val binary: Boolean = false,
) {

    var savedText: String = text
    var savedAt: Long = 0L
    var selection: Int = 0
    var loading: Boolean = false
    var externalChange: String? = null
    var message: String? = null

    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()

    val dirty: Boolean get() = text != savedText

    val name: String get() = path.substringAfterLast('/')

    val lineCount: Int get() = text.count { it == '\n' } + 1

    /** The 1 based line and column of a caret offset, for the status bar. */
    fun positionAt(offset: Int): Pair<Int, Int> {
        val safe = offset.coerceIn(0, text.length)
        val before = text.substring(0, safe)
        val line = before.count { it == '\n' } + 1
        val column = safe - (before.lastIndexOf('\n') + 1) + 1
        return line to column
    }

    /** Records the previous text, so a burst of typing can still be undone step by step. */
    fun record() {
        if (undoStack.lastOrNull() == text) return
        undoStack.addLast(text)
        if (undoStack.size > 200) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(): Boolean {
        val previous = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(text)
        text = previous
        selection = selection.coerceAtMost(text.length)
        return true
    }

    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(text)
        text = next
        selection = selection.coerceAtMost(text.length)
        return true
    }

    fun markSaved(): Long {
        savedText = text
        savedAt = System.currentTimeMillis()
        return savedAt
    }

    /** Replaces every occurrence; returns how many were replaced. */
    fun replaceAll(find: String, replacement: String): Int {
        if (find.isEmpty()) return 0
        val count = text.windowed(find.length).count { it == find }
        if (count == 0) return 0
        record()
        text = text.replace(find, replacement)
        return count
    }

    fun replaceFirst(find: String, replacement: String): Boolean {
        if (find.isEmpty()) return false
        val at = text.indexOf(find)
        if (at < 0) return false
        record()
        text = text.substring(0, at) + replacement + text.substring(at + find.length)
        selection = at + replacement.length
        return true
    }

    /** The caret offset of a 1 based line, for "go to line". */
    fun offsetOfLine(line: Int): Int {
        val target = line.coerceIn(1, lineCount)
        var offset = 0
        var current = 1
        while (current < target) {
            val next = text.indexOf('\n', offset)
            if (next < 0) return text.length
            offset = next + 1
            current++
        }
        return offset
    }
}
