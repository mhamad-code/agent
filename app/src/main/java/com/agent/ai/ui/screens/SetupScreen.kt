package com.agent.ai.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.agent.ai.setup.LinuxEnvironment
import com.agent.ai.setup.LinuxProfile
import com.agent.ai.setup.SetupPreferences
import com.agent.ai.setup.SetupStatus
import com.agent.ai.setup.batteryExempt
import com.agent.ai.setup.notificationsGranted
import com.agent.ai.terminal.LinuxRuntime
import com.agent.ai.ui.components.AgentIcons
import com.agent.ai.ui.components.AgentScreen
import com.agent.ai.ui.components.AppHeader
import com.agent.ai.ui.components.IconTile
import com.agent.ai.ui.components.LineIcon
import com.agent.ai.ui.components.Panel
import com.agent.ai.ui.theme.AgentTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The first-run setup, and the same screen from Settings. Nothing here blocks the chat: a
 * step that is skipped is asked for again the first time it is really needed.
 */
@Composable
fun SetupScreen(
    onBack: (() -> Unit)? = null,
    onStart: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = AgentTheme.palette
    val scope = rememberCoroutineScope()
    val preferences = remember { SetupPreferences(context) }

    var notifications by remember { mutableStateOf(notificationsGranted(context)) }
    var battery by remember { mutableStateOf(batteryExempt(context)) }
    var profile by remember { mutableStateOf(LinuxEnvironment.installedProfile(context)) }
    var installedProfile by remember { mutableStateOf(profile) }
    var workFolderName by remember { mutableStateOf<String?>(null) }
    var installing by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var chosenProfile by remember { mutableStateOf(LinuxProfile.Web) }

    val status = SetupStatus(
        notifications = notifications,
        battery = battery,
        linux = installedProfile != null,
        workFolder = workFolderName != null,
        profile = installedProfile,
    )

    val refresh = {
        notifications = notificationsGranted(context)
        battery = batteryExempt(context)
        installedProfile = LinuxEnvironment.installedProfile(context)
        profile = installedProfile
    }

    // Coming back from the system settings must not leave a stale check mark behind.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        workFolderName = preferences.workFolderName.first()
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifications = granted || notificationsGranted(context) }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
            val label = name?.takeIf { it.isNotBlank() } ?: "External folder"
            scope.launch { preferences.setWorkFolder(uri, label) }
            workFolderName = label
        }
    }

    AgentScreen(scrollable = true) {
        if (onBack != null) {
            AppHeader(title = "Setup", subtitle = "Everything here is optional", onBack = onBack)
        }

        Row(Modifier.padding(start = 4.dp, top = 4.dp)) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(palette.c2)
                    .border(2.dp, palette.c4, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center,
            ) {
                LineIcon(AgentIcons.Play, size = 26.dp, tint = palette.c5, strokeWidth = 3.4f)
            }
        }

        Column(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            Text(
                "Set up your workspace",
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = palette.c5,
            )
            Text(
                "Grant only what you want now. Everything here is optional.",
                fontSize = 14.sp,
                color = palette.c4,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Text(
            "${status.complete} of ${status.total} complete",
            fontSize = 13.sp,
            color = palette.c5,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val done = listOf(notifications, battery, installedProfile != null, workFolderName != null)
            done.forEach { step ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (step) palette.c4 else palette.c3)
                )
            }
        }

        // 1. Notifications
        Panel(padding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile { LineIcon(AgentIcons.Bell, size = 20.dp) }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Notifications", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
                    Text(
                        "Tells you when the agent finishes or needs approval",
                        fontSize = 12.sp,
                        color = palette.c4,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (notifications) {
                    DoneBadge()
                } else {
                    SmallAction("Allow") {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Battery
        Panel(padding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile { LineIcon(AgentIcons.Bolt, size = 20.dp) }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Battery optimization", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
                    Text(
                        "Keeps long jobs running on strict phones",
                        fontSize = 12.sp,
                        color = palette.c4,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (battery) {
                    DoneBadge()
                } else {
                    SmallAction("Fix") {
                        val opened = runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                                    .setData(Uri.parse("package:${context.packageName}"))
                            )
                        }.isSuccess
                        if (!opened) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Linux environment
        Panel(padding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile { LineIcon(AgentIcons.Terminal, size = 20.dp) }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Linux environment", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
                    Text(
                        "git, bash, node, npm and python for real commands",
                        fontSize = 12.sp,
                        color = palette.c4,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (installedProfile != null) {
                    DoneBadge()
                } else {
                    SmallAction(if (installing) "Working" else "Install") {
                        if (installing) return@SmallAction
                        installing = true
                        error = null
                        stage = "Starting"
                        progress = null
                        scope.launch {
                            preferences.setProfile(chosenProfile)
                            val result = LinuxEnvironment.install(context, chosenProfile) { line, fraction ->
                                stage = line
                                if (fraction != null) progress = fraction
                            }
                            installing = false
                            result.exceptionOrNull()?.let { failure ->
                                error = failure.message ?: failure::class.java.simpleName
                            }
                            installedProfile = LinuxEnvironment.installedProfile(context)
                            profile = installedProfile
                            if (result.isSuccess) stage = null
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LinuxProfile.entries.forEach { option ->
                    val active = option == (installedProfile ?: chosenProfile)
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) palette.c4 else palette.c1)
                            .border(1.dp, palette.c3, RoundedCornerShape(12.dp))
                            .clickable(enabled = installedProfile == null && !installing) {
                                chosenProfile = option
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            option.label,
                            fontSize = 12.sp,
                            color = if (active) palette.c0 else palette.c4,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }

            val shown = installedProfile ?: chosenProfile
            Text(
                text = "${shown.summary}. ${shown.sizeLabel} plus the base image.",
                fontSize = 12.sp,
                color = palette.c4,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (installing) {
                Text(
                    stage ?: "Working",
                    fontSize = 12.sp,
                    color = palette.c5,
                    modifier = Modifier.padding(top = 6.dp),
                )
                progress?.let { fraction ->
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(palette.c1)
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                                .height(5.dp)
                                .background(palette.c4)
                        )
                    }
                }
            }
            error?.let { message ->
                Text(
                    message,
                    fontSize = 12.sp,
                    color = palette.c5,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (installedProfile != null) {
                val size = LinuxRuntime.sizeOf(LinuxRuntime.root(context))
                Text(
                    "Installed: ${installedProfile!!.label} · ${size / (1024 * 1024)} MB",
                    fontSize = 12.sp,
                    color = palette.c4,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        // 4. Work folder
        Panel(padding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile { LineIcon(AgentIcons.Folder, size = 20.dp) }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Work folder", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
                    Text(
                        workFolderName ?: "App folder",
                        fontSize = 12.sp,
                        color = palette.c4,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (workFolderName != null) {
                    DoneBadge()
                } else {
                    SmallAction("Pick") { folderPicker.launch(null) }
                }
            }
            Text(
                "The app folder always works. An external folder is opened through Android's own " +
                    "picker, so the terminal and the agent tools keep working in the app folder " +
                    "and cannot run from the external one.",
                fontSize = 12.sp,
                color = palette.c4,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (workFolderName != null) {
                Text(
                    "Use the app folder",
                    fontSize = 12.sp,
                    color = palette.c5,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clickable {
                            scope.launch { preferences.setWorkFolder(null, null) }
                            workFolderName = null
                        },
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.c5)
                    .clickable {
                        scope.launch {
                            preferences.setDone(true)
                            onStart()
                        }
                    }
                    .padding(horizontal = 32.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Start", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.c0)
            }
            Text(
                if (status.complete == status.total) "Ready to start" else "You can finish this later",
                fontSize = 13.sp,
                color = palette.c4,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun DoneBadge() {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(palette.c4),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(AgentIcons.Check, size = 16.dp, tint = palette.c0, strokeWidth = 3f)
    }
}

@Composable
private fun SmallAction(text: String, onClick: () -> Unit) {
    val palette = AgentTheme.palette
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, palette.c4, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.c5)
    }
}
