package com.agent.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agent.ai.servers.BackgroundServers
import com.agent.ai.servers.ServerService
import com.agent.ai.ui.components.AgentIcons
import com.agent.ai.ui.components.AgentScreen
import com.agent.ai.ui.components.AppHeader
import com.agent.ai.ui.components.LineIcon
import com.agent.ai.ui.components.Panel
import com.agent.ai.ui.components.PrimaryButton
import com.agent.ai.ui.theme.AgentTheme
import com.agent.ai.ui.theme.MonoStyle

/**
 * The running servers: live logs, a Stop action, and an Open preview button once a port has
 * been detected. Starting one here is the same as asking the agent to start it.
 */
@Composable
fun ServersScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val context = LocalContext.current
    val palette = AgentTheme.palette
    val servers by BackgroundServers.servers.collectAsStateWithLifecycle()
    val logs by BackgroundServers.logs.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("dev") }
    var command by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }

    AgentScreen(scrollable = true) {
        AppHeader(
            title = "Servers",
            subtitle = "${servers.count { it.running }} running",
            onBack = onBack,
        )

        Panel(padding = PaddingValues(14.dp)) {
            Text("Start a server", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
            Field(name, "Name") { name = it }
            Spacer(Modifier.height(6.dp))
            Field(command, "Command, for example python3 app.py") { command = it }
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Start", height = 44.dp) {
                val result = BackgroundServers.start(context, name.ifBlank { "server" }, command)
                result.onSuccess {
                    ServerService.start(context)
                    error = null
                }.onFailure { error = it.message }
            }
            error?.let {
                Text(it, fontSize = 12.sp, color = palette.c5, modifier = Modifier.padding(top = 6.dp))
            }
        }

        if (servers.isEmpty()) {
            Text(
                "No server has been started. A command that keeps running belongs here, not in the " +
                    "120 second command tool.",
                fontSize = 12.sp,
                color = palette.c4,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        servers.forEach { server ->
            Panel(padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .heightIn(min = 28.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (server.running) palette.c4 else palette.c1)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (server.running) "Running" else "Stopped",
                            fontSize = 11.sp,
                            color = if (server.running) palette.c0 else palette.c4,
                        )
                    }
                    Text(
                        server.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.c5,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                    )
                    if (server.port != null) {
                        Text(":${server.port}", style = MonoStyle.copy(fontSize = 12.sp), color = palette.c4)
                    }
                }
                Text(
                    server.command,
                    style = MonoStyle.copy(fontSize = 11.sp),
                    color = palette.c4,
                    modifier = Modifier.padding(top = 6.dp),
                )

                Row(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (server.running) {
                        Action("Stop") { BackgroundServers.stop(context, server.id) }
                    }
                    if (server.port != null) {
                        Action("Open preview") { onOpenUrl("http://127.0.0.1:${server.port}/") }
                    }
                    Action(if (expanded == server.id) "Hide log" else "Log") {
                        expanded = if (expanded == server.id) null else server.id
                    }
                }

                if (expanded == server.id) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .heightIn(max = 240.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.c0)
                            .padding(8.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        val lines = logs[server.id].orEmpty().takeLast(120)
                        if (lines.isEmpty()) {
                            Text("No output yet", fontSize = 11.sp, color = palette.c4)
                        }
                        lines.forEach { line ->
                            Text(
                                line,
                                style = MonoStyle.copy(fontSize = 11.sp, lineHeight = 15.sp),
                                color = palette.c5,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (servers.any { !it.running }) {
            Text(
                "Clear the stopped ones",
                fontSize = 12.sp,
                color = palette.c5,
                modifier = Modifier
                    .clickable { BackgroundServers.clearFinished() }
                    .padding(8.dp),
            )
        }
    }
}

@Composable
private fun Field(value: String, hint: String, onChange: (String) -> Unit) {
    val palette = AgentTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.c1)
            .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(AgentIcons.ChevronRight, size = 14.dp, tint = palette.c4)
        androidx.compose.foundation.layout.Box(Modifier.weight(1f).padding(start = 8.dp)) {
            if (value.isEmpty()) {
                Text(hint, fontSize = 13.sp, color = palette.c4)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MonoStyle.copy(fontSize = 13.sp, color = palette.c5),
                cursorBrush = SolidColor(palette.c4),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Action(text: String, onClick: () -> Unit) {
    Box3(text, onClick)
}

@Composable
private fun Box3(text: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    androidx.compose.foundation.layout.Box(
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
