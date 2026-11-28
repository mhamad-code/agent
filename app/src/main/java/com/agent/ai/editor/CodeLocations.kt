package com.agent.ai.editor

/** A `file:line:column` location printed by a compiler or a test runner. */
data class PathHit(val path: String, val line: Int, val column: Int?)

/**
 * Finds the file locations in terminal output, so a compiler error can be tapped and opened
 * in the editor at the line it names. Only the last lines are scanned: old scrollback is not
 * what the user is looking at.
 */
fun findPathHits(text: String, limit: Int = 3): List<PathHit> {
    if (text.isBlank()) return emptyList()
    val pattern = Regex("""((?:[\w.\-]+/)*[\w.\-]+\.(?:py|js|mjs|cjs|jsx|ts|tsx|html|htm|css|json|md|kt|kts|java|sh|yml|yaml|xml|toml|txt)):(\d{1,7})(?::(\d{1,5}))?""")
    val hits = mutableListOf<PathHit>()
    val lines = text.lines()
    // Newest output first, because that is where the error the user just ran into lives.
    for (line in lines.asReversed()) {
        pattern.findAll(line).forEach { match ->
            val path = match.groupValues[1]
            // A URL ends in .js and a port too, so the characters before the match decide.
            val before = line.substring(0, match.range.first).takeLast(8)
            if (path.startsWith("http") || before.contains("://") || before.contains("www.")) {
                return@forEach
            }
            val hit = PathHit(
                path = path,
                line = match.groupValues[2].toIntOrNull() ?: 1,
                column = match.groupValues[3].toIntOrNull(),
            )
            if (hits.none { it.path == hit.path && it.line == hit.line }) hits += hit
        }
        if (hits.size >= limit) break
    }
    return hits.take(limit)
}
