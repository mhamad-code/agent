package com.agent.ai.setup

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.agent.ai.terminal.LinuxRuntime
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.setupDataStore by preferencesDataStore(name = "agent_setup")

/**
 * The Linux profiles offered on the setup screen and in Settings. The package lists are what
 * the environment's own package manager runs; the sizes are the download estimate shown
 * before installing, kept here in one place so the two screens cannot disagree.
 */
enum class LinuxProfile(
    val id: String,
    val label: String,
    val summary: String,
    val packages: List<String>,
    val packageMegabytes: Int,
) {
    Basic("basic", "Basic", "git and bash", listOf("git", "bash"), 12),
    Web("web", "Web", "git, bash, node and npm", listOf("git", "bash", "nodejs", "npm"), 45),
    Python("python", "Python", "git, bash, python and pip", listOf("git", "bash", "python3", "py3-pip"), 38),
    Full(
        "full",
        "Full",
        "everything above, plus the headers the packages compile against",
        listOf("git", "bash", "nodejs", "npm", "python3", "py3-pip", "build-base"),
        92,
    ),
    ;

    /** The base image is separate and already downloaded with the environment. */
    val sizeLabel: String get() = "≈ $packageMegabytes MB of packages"

    companion object {
        fun from(id: String?): LinuxProfile? = entries.firstOrNull { it.id == id }
    }
}

/** One line per step, so the progress count and the cards cannot drift apart. */
data class SetupStatus(
    val notifications: Boolean = false,
    val battery: Boolean = false,
    val linux: Boolean = false,
    val workFolder: Boolean = false,
    val profile: LinuxProfile? = null,
) {
    val complete: Int get() = listOf(notifications, battery, linux, workFolder).count { it }
    val total: Int get() = 4
}

class SetupPreferences(private val context: Context) {

    private object Keys {
        val Done = booleanPreferencesKey("setup_done")
        val WorkFolder = stringPreferencesKey("work_folder_uri")
        val WorkFolderName = stringPreferencesKey("work_folder_name")
        val Profile = stringPreferencesKey("linux_profile")
    }

    val done: Flow<Boolean> = context.setupDataStore.data.map { it[Keys.Done] ?: false }

    val workFolderUri: Flow<String?> = context.setupDataStore.data.map { it[Keys.WorkFolder] }

    val workFolderName: Flow<String?> = context.setupDataStore.data.map { it[Keys.WorkFolderName] }

    val profile: Flow<String?> = context.setupDataStore.data.map { it[Keys.Profile] }

    suspend fun isDone(): Boolean = done.first()

    suspend fun setDone(done: Boolean) {
        context.setupDataStore.edit { it[Keys.Done] = done }
    }

    suspend fun setWorkFolder(uri: Uri?, name: String?) {
        context.setupDataStore.edit { preferences ->
            if (uri == null) {
                preferences.remove(Keys.WorkFolder)
                preferences.remove(Keys.WorkFolderName)
            } else {
                preferences[Keys.WorkFolder] = uri.toString()
                preferences[Keys.WorkFolderName] = name.orEmpty()
            }
        }
    }

    suspend fun setProfile(profile: LinuxProfile?) {
        context.setupDataStore.edit { preferences ->
            if (profile == null) preferences.remove(Keys.Profile) else preferences[Keys.Profile] = profile.id
        }
    }

    /** Reads the live state of every step, without changing anything. */
    fun status(): SetupStatus {
        val installed = LinuxEnvironment.installedProfile(context)
        return SetupStatus(
            notifications = notificationsGranted(context),
            battery = batteryExempt(context),
            linux = installed != null && LinuxRuntime.isProotInstalled(context),
            workFolder = false,
            profile = installed,
        )
    }

    fun notificationsGranted(): Boolean = notificationsGranted(context)

    fun batteryExempt(): Boolean = batteryExempt(context)
}

fun notificationsGranted(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 33) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    return manager.areNotificationsEnabled()
}

fun batteryExempt(context: Context): Boolean {
    val power = context.getSystemService(PowerManager::class.java) ?: return false
    return power.isIgnoringBatteryOptimizations(context.packageName)
}

/**
 * Installs the Linux environment and a profile in it. Everything is reported as a stage and a
 * fraction, so the screen can show progress and a log line without knowing the details.
 */
object LinuxEnvironment {

    fun marker(context: Context): File = File(LinuxRuntime.root(context), "profile")

    /** The profile that finished installing, or null. */
    fun installedProfile(context: Context): LinuxProfile? {
        if (!LinuxRuntime.isProotInstalled(context)) return null
        val file = marker(context)
        if (!file.isFile) return null
        return LinuxProfile.from(file.readText().trim())
    }

    suspend fun install(
        context: Context,
        profile: LinuxProfile,
        onStage: (String, Float?) -> Unit = { _, _ -> },
    ): Result<Unit> {
        if (!LinuxRuntime.isProotInstalled(context)) {
            val rootfs = File(LinuxRuntime.rootfs(context), "bin/sh").isFile
            return Result.failure(
                IllegalStateException(
                    if (rootfs) {
                        "The base image is unpacked, but the proot binary is not in the app. " +
                            "Linux packages cannot be installed until it is added."
                    } else {
                        "The Linux environment needs the proot binary, which this build does not include."
                    }
                )
            )
        }
        return LinuxRuntime.installRootfs(context) { done, total ->
            val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
            onStage("Downloading the base image", fraction)
        }.mapCatching {
            onStage("Installing ${profile.label} packages", null)
            val result = LinuxRuntime.runInEnvironment(
                context = context,
                command = "apk update && apk add --no-cache ${profile.packages.joinToString(" ")}",
                timeoutSeconds = 15 * 60,
                onLine = { line -> onStage(line.take(160), null) },
            )
            if (!result.ok) error(result.output.takeLast(400).ifBlank { "The package manager failed." })
            marker(context).writeText(profile.id)
            Unit
        }
    }

    fun reset(context: Context) {
        marker(context).delete()
        LinuxRuntime.deleteAll(context)
    }
}
