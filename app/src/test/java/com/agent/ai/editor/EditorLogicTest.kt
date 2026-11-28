package com.agent.ai.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorLogicTest {

    @Test
    fun `undo and redo walk the history`() {
        val doc = EditorDoc("a.py", "print(1)", "Python", "\n")
        doc.record()
        doc.text = "print(2)"
        doc.record()
        doc.text = "print(3)"

        assertTrue(doc.undo())
        assertEquals("print(2)", doc.text)
        assertTrue(doc.undo())
        assertEquals("print(1)", doc.text)
        assertFalse(doc.undo())
        assertTrue(doc.redo())
        assertEquals("print(2)", doc.text)
    }

    @Test
    fun `dirty follows the saved text`() {
        val doc = EditorDoc("a.txt", "one", "Text", "\n")
        assertFalse(doc.dirty)
        doc.text = "two"
        assertTrue(doc.dirty)
        doc.markSaved()
        assertFalse(doc.dirty)
    }

    @Test
    fun `replace all counts what it replaced`() {
        val doc = EditorDoc("a.js", "let a = 1; a = a + 1;", "JavaScript", "\n")
        assertEquals(3, doc.replaceAll("a", "b"))
        assertEquals("let b = 1; b = b + 1;", doc.text)
        assertEquals(0, doc.replaceAll("zzz", "y"))
    }

    @Test
    fun `go to line returns the offset of that line`() {
        val doc = EditorDoc("a.txt", "one\ntwo\nthree", "Text", "\n")
        assertEquals(0, doc.offsetOfLine(1))
        assertEquals(4, doc.offsetOfLine(2))
        assertEquals(8, doc.offsetOfLine(3))
        // Past the last line lands on the last line instead of throwing.
        assertEquals(8, doc.offsetOfLine(99))
        assertEquals(0, doc.offsetOfLine(-5))
    }

    @Test
    fun `position reports one based line and column`() {
        val doc = EditorDoc("a.txt", "abc\ndef", "Text", "\n")
        assertEquals(1 to 1, doc.positionAt(0))
        assertEquals(1 to 4, doc.positionAt(3))
        assertEquals(2 to 1, doc.positionAt(4))
    }

    @Test
    fun `highlighter marks comments strings keywords and numbers`() {
        val spans = CodeSyntax.spans("# note\nx = 42\nprint(x)", "Python")
        assertTrue(spans.any { it.kind == CodeKind.Comment })
        assertTrue(spans.any { it.kind == CodeKind.Number })
        assertTrue(spans.any { it.kind == CodeKind.Function })
        assertTrue(spans.all { it.start >= 0 && it.end <= 27 && it.start < it.end })
    }

    @Test
    fun `highlighter does not highlight inside a comment`() {
        val code = "# return 5\ndef x(): pass"
        val spans = CodeSyntax.spans(code, "Python")
        assertTrue(spans.none { it.kind == CodeKind.Keyword && it.start < 8 })
    }

    @Test
    fun `terminal locations are found newest first and deduplicated`() {
        val text = "Traceback\napp.py:12:5: error\nlib/x.js:3:1: error\napp.py:12:5: error again"
        val hits = findPathHits(text, limit = 3)
        assertEquals(2, hits.size)
        assertEquals("app.py", hits[0].path)
        assertEquals(12, hits[0].line)
        assertEquals(5, hits[0].column)
    }

    @Test
    fun `a web address is not treated as a file location`() {
        assertTrue(findPathHits("see https://example.com/a.js:1:2").isEmpty())
    }
}
