package com.agent.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agent.ai.editor.EditorHub
import com.agent.ai.files.WorkspaceEvents
import com.agent.ai.files.WorkspaceFiles
import com.agent.ai.ui.components.AgentIcons
import com.agent.ai.ui.components.AgentScreen
import com.agent.ai.ui.components.AppHeader
import com.agent.ai.ui.components.LineIcon
import com.agent.ai.ui.components.OutlineButton
import com.agent.ai.ui.components.Panel
import com.agent.ai.ui.theme.AgentTheme
import com.agent.ai.ui.theme.MonoStyle
import kotlinx.coroutines.launch

/**
 * The project tree. The same folder the agent works in, with a dot on the files it changed.
 * Long press a row to rename, move or delete; a delete keeps the bytes so Undo can restore them.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    onBack: () -> Unit,
    onOpenEditor: () -> Unit,
) {
    val context = LocalContext.current
    val palette = AgentTheme.palette
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var rows by remember { mutableStateOf<List<FileNode>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleted by remember { mutableStateOf<WorkspaceFiles.Deleted?>(null) }
    var action by remember { mutableStateOf<FileNode?>(null) }
    var creating by remember { mutableStateOf(false) }
    var creatingFolder by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<FileNode?>(null) }
    val changes by WorkspaceEvents.changed.collectAsStateWithLifecycle()

    suspend fun reload() {
        runCatching {
            val result = mutableListOf<FileNode>()
            suspend fun walk(path: String, depth: Int) {
                if (depth > 12) return
                WorkspaceFiles.children(context, path).forEach { entry ->
                    result += FileNode(entry, depth)
                    if (entry.directory && entry.path in expanded) walk(entry.path, depth + 1)
                }
            }
            walk(".", 0)
            rows = result
            error = null
        }.onFailure { error = it.message }
    }

    LaunchedEffect(expanded, creating) { reload() }

    AgentScreen(scrollable = false, gap = 8.dp) {
        AppHeader(
            title = "Files",
            subtitle = WorkspaceFiles.folderName(context),
            onBack = onBack,
            trailing = {
                SquareAction(AgentIcons.Plus, "New file") {
                    newName = ""
                    creating = true
                }
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(palette.c2)
                .border(1.dp, palette.c3, RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LineIcon(AgentIcons.Search, size = 16.dp, tint = palette.c4)
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                if (query.isEmpty()) {
                    Text("Search files", fontSize = 14.sp, color = palette.c4)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = palette.c5),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.c4),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {}),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                SquareAction(AgentIcons.X, "Clear search") { query = "" }
            }
        }

        Panel(padding = PaddingValues(vertical = 4.dp)) {
            val shown = rows.filter { row ->
                query.isBlank() ||
                    row.entry.name.contains(query, ignoreCase = true) ||
                    row.entry.path.contains(query, ignoreCase = true)
            }
            if (shown.isEmpty()) {
                Text(
                    text = error ?: if (query.isBlank()) "This folder is empty" else "No file matches \"$query\"",
                    fontSize = 13.sp,
                    color = palette.c4,
                    modifier = Modifier.padding(16.dp),
                )
            }
            LazyColumn(Modifier.heightIn(max = 520.dp)) {
                items(shown, key = { it.entry.path }) { row ->
                    FileRow(
                        row = row,
                        changed = changes.containsKey(row.entry.path),
                        onClick = {
                            if (row.entry.directory) {
                                expanded = if (row.entry.path in expanded) {
                                    expanded - row.entry.path
                                } else {
                                    expanded + row.entry.path
                                }
                            } else {
                                scope.launch {
                                    val result = EditorHub.open(context, row.entry.path)
                                    if (result.isSuccess) onOpenEditor() else {
                                        error = result.exceptionOrNull()?.message
                                    }
                                }
                            }
                        },
                        onLongClick = { action = row },
                    )
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlineButton("New folder", modifier = Modifier.weight(1f), height = 44.dp) {
                newName = ""
                creatingFolder = true
            }
            OutlineButton("New file", modifier = Modifier.weight(1f), height = 44.dp) {
                newName = ""
                creating = true
            }
        }

        if (deleted != null) {
            Panel(padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Deleted ${deleted!!.path}",
                        fontSize = 13.sp,
                        color = palette.c5,
                        modifier = Modifier.weight(1f),
                    )
                    SmallTextAction("Undo") {
                        val snapshot = deleted
                        deleted = null
                        if (snapshot != null) scope.launch {
                            WorkspaceFiles.restore(context, snapshot)
                            reload()
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))
        Text(
            "A dot means the agent changed the file. Hold a file to rename, move or delete it, with undo.",
            fontSize = 12.sp,
            color = palette.c4,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }

    // Rename or move
    renaming?.let { row ->
        var value by remember(row.entry.path) { mutableStateOf(row.entry.path) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename or move", color = palette.c5) },
            text = {
                Column {
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it },
                        singleLine = true,
                        textStyle = MonoStyle.copy(fontSize = 13.sp, color = palette.c5),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.c4),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.c1)
                            .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    )
                    Text(
                        "A path with slashes moves the file into that folder.",
                        fontSize = 12.sp,
                        color = palette.c4,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val from = row.entry.path
                    renaming = null
                    if (value.isNotBlank() && value != from) scope.launch {
                        runCatching { WorkspaceFiles.rename(context, from, value.trim()) }
                            .onFailure { error = it.message }
                        reload()
                    }
                }) { Text("Save", color = palette.c5) }
            },
            dismissButton = {
                TextButton(onClick = { renaming = null }) { Text("Cancel", color = palette.c4) }
            },
        )
    }

    // Actions for the held file
    action?.let { row ->
        AlertDialog(
            onDismissRequest = { action = null },
            title = { Text(row.entry.name, color = palette.c5) },
            text = { Text(row.entry.path, fontSize = 12.sp, color = palette.c4) },
            confirmButton = {
                TextButton(onClick = {
                    action = null
                    renaming = row
                }) { Text("Rename", color = palette.c5) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val target = row
                        action = null
                        scope.launch {
                            runCatching { WorkspaceFiles.delete(context, target.entry.path) }
                                .onSuccess { deleted = it }
                                .onFailure { error = it.message }
                            reload()
                        }
                    }) { Text("Delete", color = palette.c4) }
                    TextButton(onClick = { action = null }) { Text("Cancel", color = palette.c4) }
                }
            },
        )
    }

    // New file or folder
    if (creating || creatingFolder) {
        val folder = creatingFolder
        AlertDialog(
            onDismissRequest = { creating = false; creatingFolder = false },
            title = { Text(if (folder) "New folder" else "New file", color = palette.c5) },
            text = {
                BasicTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    textStyle = MonoStyle.copy(fontSize = 13.sp, color = palette.c5),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.c4),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.c1)
                        .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newName.trim()
                    creating = false
                    creatingFolder = false
                    if (name.isNotEmpty()) scope.launch {
                        runCatching {
                            if (folder) WorkspaceFiles.createFolder(context, name)
                            else WorkspaceFiles.create(context, name)
                        }.onFailure { error = it.message }
                        reload()
                        if (!folder) {
                            EditorHub.open(context, name)
                            onOpenEditor()
                        }
                    }
                }) { Text("Create", color = palette.c5) }
            },
            dismissButton = {
                TextButton(onClick = { creating = false; creatingFolder = false }) {
                    Text("Cancel", color = palette.c4)
                }
            },
        )
    }
}

private data class FileNode(val entry: WorkspaceFiles.Entry, val depth: Int)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    row: FileNode,
    changed: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val palette = AgentTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = (12 + row.depth * 16).dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LineIcon(
            if (row.entry.directory) AgentIcons.Folder else AgentIcons.FileText,
            size = 18.dp,
            tint = palette.c4,
        )
        Text(
            row.entry.name,
            fontSize = 14.sp,
            color = palette.c5,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        if (!row.entry.directory && row.entry.sizeBytes > 0) {
            Text(
                "${row.entry.sizeBytes / 1024} KB",
                fontSize = 11.sp,
                color = palette.c4,
            )
        }
        if (changed) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.c5)
            )
        }
    }
}

@Composable
private fun SquareAction(icon: List<String>, label: String, onClick: () -> Unit) {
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
private fun SmallTextAction(text: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, palette.c4, RoundedCornerShape(10.dp))
            .clickable(onClickLabel = text, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
    }
}
