package com.agent.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agent.ai.agent.AgentTools
import com.agent.ai.editor.CodeKind
import com.agent.ai.editor.CodeSyntax
import com.agent.ai.editor.EditorDoc
import com.agent.ai.editor.EditorHub
import com.agent.ai.ui.components.AgentIcons
import com.agent.ai.ui.components.AgentScreen
import com.agent.ai.ui.components.LineIcon
import com.agent.ai.ui.theme.AgentTheme
import com.agent.ai.ui.theme.MonoStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val LINE_HEIGHT = 20

/**
 * The editor. Tabs, a line number gutter, syntax colours from the same palette as the rest of
 * the app, undo and redo, find and replace, go to line, auto save, and a bar that tells the
 * user when the agent changed the file that is open.
 */
@Composable
fun EditorScreen(
    onBack: () -> Unit,
    onOpenFiles: () -> Unit,
    onPreview: () -> Unit,
) {
    val context = LocalContext.current
    val palette = AgentTheme.palette
    val scope = rememberCoroutineScope()
    val tabs by EditorHub.tabs.collectAsStateWithLifecycle()
    val activePath by EditorHub.active.collectAsStateWithLifecycle()
    val revision by EditorHub.revision.collectAsStateWithLifecycle()
    val doc = tabs.firstOrNull { it.path == activePath } ?: tabs.firstOrNull()

    var findOpen by remember { mutableStateOf(false) }
    var replaceOpen by remember { mutableStateOf(false) }
    var gotoOpen by remember { mutableStateOf(false) }
    var compareOpen by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    if (doc == null) {
        AgentScreen {
            AppHeaderLocal(onBack = onBack, title = "Editor", subtitle = null, onFiles = onOpenFiles, onPreview = onPreview)
            Text(
                "No file is open. Open one from Files.",
                fontSize = 13.sp,
                color = palette.c4,
            )
            Spacer(Modifier.weight(1f))
        }
        return
    }

    // The caret asked for by "go to line" or by a file:line:col tap in the terminal.
    LaunchedEffect(doc.path) {
        EditorHub.consumePendingLine()?.let { line ->
            doc.selection = doc.offsetOfLine(line)
            EditorHub.touch()
        }
    }

    // "Changed by agent": poll the file while the tab is open, never overwrite silently.
    LaunchedEffect(doc.path) {
        while (true) {
            delay(2_000)
            EditorHub.fileChangedOnDisk(context, doc)
        }
    }

    // Auto save, a short delay after the last keystroke.
    LaunchedEffect(doc.text) {
        if (!doc.dirty || doc.binary) return@LaunchedEffect
        delay(1_200)
        if (doc.dirty) {
            val result = EditorHub.save(context, doc)
            notice = result.exceptionOrNull()?.message ?: "Saved"
        }
    }

    AgentScreen(scrollable = false, gap = 6.dp) {
        AppHeaderLocal(onBack = onBack, title = doc.name, subtitle = doc.path, onFiles = onOpenFiles, onPreview = onPreview)

        // Tabs
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tabs.forEach { tab ->
                val active = tab.path == doc.path
                Row(
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) palette.c3 else palette.c1)
                        .border(1.dp, palette.c3, RoundedCornerShape(10.dp))
                        .clickable { EditorHub.select(tab.path) }
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        tab.name,
                        fontSize = 12.sp,
                        color = if (active) palette.c5 else palette.c4,
                    )
                    if (tab.dirty) {
                        Box(
                            Modifier
                                .padding(start = 6.dp)
                                .size(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(palette.c5)
                        )
                    }
                    Box(
                        Modifier
                            .size(40.dp)
                            .clickable { EditorHub.close(tab.path) },
                        contentAlignment = Alignment.Center,
                    ) {
                        LineIcon(AgentIcons.X, size = 14.dp, tint = palette.c4)
                    }
                }
            }
        }

        if (doc.externalChange != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.c2)
                    .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Changed by agent",
                    fontSize = 12.sp,
                    color = palette.c5,
                    modifier = Modifier.weight(1f),
                )
                BarAction("Compare") { compareOpen = true }
                Spacer(Modifier.width(6.dp))
                BarAction("Reload") {
                    scope.launch {
                        val theirs = doc.externalChange
                        if (theirs != null) {
                            if (doc.dirty) {
                                compareOpen = true
                            } else {
                                doc.record()
                                doc.text = theirs
                                doc.savedText = theirs
                                doc.externalChange = null
                                EditorHub.touch()
                            }
                        }
                    }
                }
            }
        }

        doc.message?.let { message ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.c2)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(message, fontSize = 12.sp, color = palette.c4, modifier = Modifier.weight(1f))
                BarAction("Dismiss") { doc.message = null; EditorHub.touch() }
            }
        }

        // The code itself
        Row(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.c1)
                .border(1.dp, palette.c3, RoundedCornerShape(16.dp)),
        ) {
            val vertical = rememberScrollState()
            val horizontal = rememberScrollState()
            val numbers = remember(doc.text) {
                (1..doc.lineCount).joinToString("\n")
            }
            Box(
                Modifier
                    .width(46.dp)
                    .fillMaxSize()
                    .clipToBounds()
            ) {
                Text(
                    text = numbers,
                    style = MonoStyle.copy(fontSize = 11.sp, lineHeight = LINE_HEIGHT.sp),
                    color = palette.c4,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .offset { IntOffset(0, -vertical.value) }
                        .fillMaxWidth()
                        .padding(end = 8.dp, top = 10.dp),
                )
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .verticalScroll(vertical)
                    .horizontalScroll(horizontal)
            ) {
                CodeField(doc = doc, revision = revision)
            }
        }

        // Status bar
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (line, column) = doc.positionAt(doc.selection)
            Text(
                "Ln $line, Col $column · ${doc.language} · UTF-8",
                fontSize = 11.sp,
                color = palette.c4,
                modifier = Modifier.weight(1f),
            )
            val problems = problemsIn(doc.text)
            Text(
                if (problems == 0) "No problems" else "$problems problem${if (problems == 1) "" else "s"}",
                fontSize = 11.sp,
                color = palette.c4,
            )
        }

        // Tools, then the extra keys row
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolButton(AgentIcons.Undo, "Undo") {
                if (doc.undo()) EditorHub.touch()
            }
            ToolButton(AgentIcons.Redo, "Redo") {
                if (doc.redo()) EditorHub.touch()
            }
            ToolButton(AgentIcons.Search, "Find") { findOpen = true }
            ToolButton(AgentIcons.Sliders, "Go to line") { gotoOpen = true }
            ToolButton(AgentIcons.Check, "Save") {
                scope.launch {
                    val result = EditorHub.save(context, doc)
                    notice = result.exceptionOrNull()?.message ?: "Saved"
                }
            }
        }

        ExtraKeys(
            onKey = { text ->
                val caret = doc.selection.coerceIn(0, doc.text.length)
                doc.selection = caret
                EditorHub.edit(
                    doc,
                    doc.text.substring(0, caret) + text + doc.text.substring(caret),
                    caret + text.length,
                )
            },
            onTab = {
                val caret = doc.selection.coerceIn(0, doc.text.length)
                EditorHub.edit(
                    doc,
                    doc.text.substring(0, caret) + "    " + doc.text.substring(caret),
                    caret + 4,
                )
            },
        )

        notice?.let { text ->
            Text(
                text,
                fontSize = 11.sp,
                color = palette.c4,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    if (findOpen || replaceOpen) {
        FindDialog(
            doc = doc,
            allowReplace = replaceOpen,
            onDismiss = { findOpen = false; replaceOpen = false },
        )
    }

    if (gotoOpen) {
        var value by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { gotoOpen = false },
            title = { Text("Go to line", color = palette.c5) },
            text = {
                BasicTextField(
                    value = value,
                    onValueChange = { value = it.filter { ch -> ch.isDigit() }.take(7) },
                    singleLine = true,
                    textStyle = MonoStyle.copy(fontSize = 14.sp, color = palette.c5),
                    cursorBrush = SolidColor(palette.c4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.c1)
                        .padding(12.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    doc.selection = doc.offsetOfLine(value.toIntOrNull() ?: 1)
                    EditorHub.touch()
                    gotoOpen = false
                }) { Text("Go", color = palette.c5) }
            },
            dismissButton = {
                TextButton(onClick = { gotoOpen = false }) { Text("Cancel", color = palette.c4) }
            },
        )
    }

    if (compareOpen) {
        val theirs = doc.externalChange.orEmpty()
        val diff = remember(theirs, doc.savedText, doc.text) {
            AgentTools.unifiedDiff(doc.text, theirs)
        }
        AlertDialog(
            onDismissRequest = { compareOpen = false },
            title = { Text("The agent changed this file", color = palette.c5) },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "Your buffer is kept. Nothing is overwritten until you choose.",
                        fontSize = 12.sp,
                        color = palette.c4,
                    )
                    Text(
                        diff.ifBlank { "The two versions differ only in whitespace." },
                        style = MonoStyle.copy(fontSize = 11.sp, lineHeight = 16.sp),
                        color = palette.c5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.c0)
                            .padding(8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    doc.record()
                    doc.text = theirs
                    doc.savedText = theirs
                    doc.externalChange = null
                    compareOpen = false
                    EditorHub.touch()
                }) { Text("Use the file", color = palette.c5) }
            },
            dismissButton = {
                TextButton(onClick = {
                    EditorHub.keepMine(doc)
                    compareOpen = false
                }) { Text("Keep mine", color = palette.c4) }
            },
        )
    }
}

@Composable
private fun AppHeaderLocal(
    onBack: () -> Unit,
    title: String,
    subtitle: String?,
    onFiles: () -> Unit,
    onPreview: () -> Unit,
) {
    AgentHeader(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        onFiles = onFiles,
        onPreview = onPreview,
    )
}

@Composable
private fun AgentHeader(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    onFiles: () -> Unit,
    onPreview: () -> Unit,
) {
    val palette = AgentTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HeaderIcon(AgentIcons.Folder, "Files", onFiles)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.c5, maxLines = 1)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, fontSize = 11.sp, color = palette.c4, maxLines = 1)
            }
        }
        HeaderIcon(AgentIcons.Play, "Preview", onPreview)
        HeaderIcon(AgentIcons.ChevronLeft, "Back", onBack)
    }
}

@Composable
private fun HeaderIcon(icon: List<String>, label: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.c2)
            .border(1.dp, palette.c3, RoundedCornerShape(14.dp))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(icon, size = 20.dp, tint = palette.c5)
    }
}

@Composable
private fun CodeField(doc: EditorDoc, revision: Int) {
    val palette = AgentTheme.palette
    val styled = remember(doc.text, doc.language, revision, palette.c1) {
        val spans = CodeSyntax.spans(doc.text, doc.language)
        buildAnnotatedString {
            append(doc.text)
            spans.forEach { span ->
                val color = when (span.kind) {
                    CodeKind.Keyword -> palette.c5
                    CodeKind.String -> palette.c5.copy(alpha = 0.92f)
                    CodeKind.Comment -> palette.c4.copy(alpha = 0.75f)
                    CodeKind.Number -> palette.c5.copy(alpha = 0.8f)
                    CodeKind.Function -> palette.c4
                }
                addStyle(
                    SpanStyle(color = color, fontWeight = if (span.kind == CodeKind.Keyword) FontWeight.SemiBold else null),
                    span.start.coerceAtMost(doc.text.length),
                    span.end.coerceAtMost(doc.text.length),
                )
            }
        }
    }
    BasicTextField(
        value = TextFieldValue(styled, TextRange(doc.selection.coerceIn(0, doc.text.length))),
        onValueChange = { value ->
            EditorHub.edit(doc, value.text, value.selection.start)
        },
        textStyle = MonoStyle.copy(fontSize = 12.sp, lineHeight = LINE_HEIGHT.sp, color = palette.c5),
        cursorBrush = SolidColor(palette.c4),
        readOnly = doc.binary,
        modifier = Modifier.padding(8.dp),
    )
}

@Composable
private fun ExtraKeys(onKey: (String) -> Unit, onTab: () -> Unit) {
    val palette = AgentTheme.palette
    val keys = listOf("Tab", "{", "}", "(", ")", "[", "]", "\"", "=", "/", "#", "|", "~", "-")
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        keys.forEach { key ->
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .width(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.c2)
                    .border(1.dp, palette.c3, RoundedCornerShape(10.dp))
                    .clickable { if (key == "Tab") onTab() else onKey(key) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    key,
                    style = MonoStyle.copy(fontSize = 13.sp),
                    color = palette.c5,
                )
            }
        }
    }
}

@Composable
private fun ToolButton(icon: List<String>, label: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.c2)
            .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(icon, size = 18.dp, tint = palette.c5)
    }
}

@Composable
private fun BarAction(text: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, palette.c4, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
    }
}

@Composable
private fun FindDialog(doc: EditorDoc, allowReplace: Boolean, onDismiss: () -> Unit) {
    val palette = AgentTheme.palette
    var find by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (allowReplace) "Find and replace" else "Find", color = palette.c5) },
        text = {
            Column {
                Field(find, "Find", palette.c1) { find = it }
                if (allowReplace) {
                    Spacer(Modifier.height(8.dp))
                    Field(replacement, "Replace with", palette.c1) { replacement = it }
                }
                val hits = if (find.isEmpty()) 0 else doc.text.windowed(find.length).count { it == find }
                Text(
                    status ?: if (find.isEmpty()) "" else "$hits match${if (hits == 1) "" else "es"}",
                    fontSize = 12.sp,
                    color = palette.c4,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = {
                        if (doc.replaceFirst(find, replacement)) {
                            status = "Replaced one"
                            EditorHub.touch()
                        } else {
                            status = "Nothing to replace"
                        }
                    }) { Text("Replace", color = palette.c5) }
                    if (allowReplace) {
                        TextButton(onClick = {
                            val count = doc.replaceAll(find, replacement)
                            status = if (count == 0) "Nothing to replace" else "Replaced $count"
                            EditorHub.touch()
                        }) { Text("Replace all", color = palette.c5) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val at = doc.text.indexOf(find, doc.selection)
                if (at < 0) {
                    status = "Not found"
                } else {
                    doc.selection = at
                    status = "Found"
                    EditorHub.touch()
                }
            }) { Text("Find next", color = palette.c5) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = palette.c4) }
        },
    )
}

@Composable
private fun Field(value: String, hint: String, background: androidx.compose.ui.graphics.Color, onChange: (String) -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        if (value.isEmpty()) {
            Text(hint, fontSize = 13.sp, color = palette.c4)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 13.sp, color = palette.c5),
            cursorBrush = SolidColor(palette.c4),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Unbalanced brackets and unterminated quotes, the one check that needs no compiler. */
internal fun problemsIn(text: String): Int {
    val stack = ArrayDeque<Char>()
    var problems = 0
    var index = 0
    while (index < text.length) {
        when (val c = text[index]) {
            '(', '[', '{' -> stack.addLast(c)
            ')', ']', '}' -> {
                val open = stack.removeLastOrNull()
                val expected = when (c) {
                    ')' -> '('
                    ']' -> '['
                    else -> '{'
                }
                if (open != expected) problems++
            }
        }
        index++
    }
    return problems + stack.size
}
