package com.agent.ai.editor

/**
 * A small, dependency free highlighter. It is deliberately a plain function of the text, so
 * the colours are the same on every device and the rules can be tested without Android.
 */
enum class CodeKind { Keyword, String, Comment, Number, Function }

data class CodeSpan(val start: Int, val end: Int, val kind: CodeKind)

object CodeSyntax {

    private val keywords = mapOf(
        "Python" to setOf(
            "and", "as", "assert", "async", "await", "break", "class", "continue", "def", "del",
            "elif", "else", "except", "False", "finally", "for", "from", "global", "if", "import",
            "in", "is", "lambda", "None", "nonlocal", "not", "or", "pass", "raise", "return",
            "True", "try", "while", "with", "yield", "self",
        ),
        "JavaScript" to setOf(
            "const", "let", "var", "function", "return", "if", "else", "for", "while", "do",
            "class", "extends", "new", "this", "import", "export", "default", "from", "await",
            "async", "try", "catch", "finally", "throw", "typeof", "instanceof", "null",
            "undefined", "true", "false", "switch", "case", "break", "continue", "of", "in",
        ),
        "TypeScript" to setOf(
            "const", "let", "var", "function", "return", "if", "else", "for", "while", "class",
            "interface", "type", "enum", "import", "export", "default", "from", "await", "async",
            "try", "catch", "null", "undefined", "true", "false", "extends", "implements",
        ),
        "Kotlin" to setOf(
            "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "when",
            "for", "while", "do", "try", "catch", "finally", "throw", "import", "package",
            "private", "public", "internal", "protected", "override", "suspend", "null", "true",
            "false", "this", "super", "data", "sealed", "enum", "companion", "is", "as", "in",
        ),
        "Java" to setOf(
            "class", "interface", "enum", "public", "private", "protected", "static", "final",
            "void", "int", "long", "double", "float", "boolean", "char", "return", "if", "else",
            "for", "while", "try", "catch", "finally", "throw", "new", "this", "super", "import",
            "package", "extends", "implements", "null", "true", "false",
        ),
        "Shell" to setOf(
            "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case",
            "esac", "function", "export", "local", "return", "echo", "cd", "source",
        ),
        "CSS" to setOf("@media", "@import", "important", "from", "to"),
        "HTML" to emptySet(),
        "JSON" to setOf("true", "false", "null"),
        "YAML" to setOf("true", "false", "null"),
        "Markdown" to emptySet(),
        "Text" to emptySet(),
        "XML" to emptySet(),
        "Config" to emptySet(),
        "Binary" to emptySet(),
    )

    private val hashComment = setOf("Python", "Shell", "YAML", "Config")
    private val slashComment = setOf(
        "JavaScript", "TypeScript", "Kotlin", "Java", "CSS", "JSON",
    )

    /**
     * Returns spans in reading order, never overlapping. Only the first 200 000 characters are
     * scanned, so a huge paste cannot make typing lag.
     */
    fun spans(text: String, language: String, limit: Int = 200_000): List<CodeSpan> {
        if (text.isEmpty()) return emptyList()
        val view = text.take(limit)
        val result = mutableListOf<CodeSpan>()
        val words = keywords[language] ?: emptySet()
        var index = 0

        if (language == "HTML" || language == "XML") {
            // Tags and attribute values only; the text between them is left alone.
            var position = 0
            while (position < view.length) {
                val open = view.indexOf('<', position)
                if (open < 0) break
                val close = view.indexOf('>', open).let { if (it < 0) view.length - 1 else it }
                result += CodeSpan(open, (close + 1).coerceAtMost(view.length), CodeKind.Keyword)
                var quote = view.indexOf('"', open)
                while (quote in open..close) {
                    val end = view.indexOf('"', quote + 1)
                    if (end < 0 || end > close) break
                    result += CodeSpan(quote, end + 1, CodeKind.String)
                    quote = view.indexOf('"', end + 1)
                }
                position = close + 1
            }
            return result
        }

        while (index < view.length) {
            val c = view[index]
            // Comments first: nothing inside a comment is highlighted again.
            if (language in hashComment && c == '#') {
                val end = view.indexOf('\n', index).let { if (it < 0) view.length else it }
                result += CodeSpan(index, end, CodeKind.Comment)
                index = end
                continue
            }
            if (language in slashComment && c == '/' && index + 1 < view.length) {
                val next = view[index + 1]
                if (next == '/') {
                    val end = view.indexOf('\n', index).let { if (it < 0) view.length else it }
                    result += CodeSpan(index, end, CodeKind.Comment)
                    index = end
                    continue
                }
                if (next == '*') {
                    val end = view.indexOf("*/", index + 2).let { if (it < 0) view.length else it + 2 }
                    result += CodeSpan(index, end, CodeKind.Comment)
                    index = end
                    continue
                }
            }
            if (c == '"' || c == '\'' || c == '`') {
                var end = index + 1
                while (end < view.length) {
                    val ch = view[end]
                    if (ch == '\\') {
                        end += 2
                        continue
                    }
                    if (ch == c) {
                        end++
                        break
                    }
                    if (ch == '\n' && c != '`') break
                    end++
                }
                result += CodeSpan(index, end.coerceAtMost(view.length), CodeKind.String)
                index = end
                continue
            }
            if (c.isDigit() && (index == 0 || !view[index - 1].isLetterOrDigit())) {
                var end = index
                while (end < view.length && (view[end].isLetterOrDigit() || view[end] == '.')) end++
                result += CodeSpan(index, end, CodeKind.Number)
                index = end
                continue
            }
            if (c.isLetter() || c == '_' || c == '@' || c == '$') {
                var end = index
                while (end < view.length && (view[end].isLetterOrDigit() || view[end] == '_')) end++
                val word = view.substring(index, end)
                if (word in words) {
                    result += CodeSpan(index, end, CodeKind.Keyword)
                } else {
                    var cursor = end
                    while (cursor < view.length && view[cursor] == ' ') cursor++
                    if (cursor < view.length && view[cursor] == '(') {
                        result += CodeSpan(index, end, CodeKind.Function)
                    }
                }
                index = end.coerceAtLeast(index + 1)
                continue
            }
            index++
        }
        return result
    }
}
