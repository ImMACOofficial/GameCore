package com.immaco.gamecore

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext

/** Per-game choices made before launch. The sidebar reads and updates the same values. */
data class LaunchSettings(
    val sidebar: Boolean = true,
    val ram: Boolean = true,
    val cpu: Boolean = true,
    val ping: Boolean = false,
    val temp: Boolean = true,
    val volume: Int = -1,
    val brightness: Int = -1,
    val quiet: Boolean = false,
    val ask: Boolean = true,
) {
    fun save(context: Context, key: String) {
        val text = listOf(sidebar, ram, cpu, ping, temp, volume, brightness, quiet, ask).joinToString(",")
        context.getSharedPreferences("launch", Context.MODE_PRIVATE).edit().putString(key, text).apply()
    }

    companion object {
        const val DEFAULT = "default"

        fun load(context: Context, key: String): LaunchSettings {
            val prefs = context.getSharedPreferences("launch", Context.MODE_PRIVATE)
            val text = prefs.getString(key, null) ?: prefs.getString(DEFAULT, null) ?: return LaunchSettings()
            val v = text.split(",")
            if (v.size != 9) return LaunchSettings()
            return LaunchSettings(
                v[0].toBoolean(), v[1].toBoolean(), v[2].toBoolean(), v[3].toBoolean(), v[4].toBoolean(),
                v[5].toIntOrNull() ?: -1, v[6].toIntOrNull() ?: -1, v[7].toBoolean(), v[8].toBoolean(),
            )
        }
    }
}

/** Plays the chosen start animation, then opens the game. */
fun playGame(context: Context, store: Store, app: AppEntry) {
    LaunchFx.request = LaunchFx.Request(app, store.game(app.pkg).name.ifBlank { app.label }) {
        startGame(context, store, app.pkg)
    }
}

private fun startGame(context: Context, store: Store, pkg: String) {
    val settings = LaunchSettings.load(context, pkg)
    if (settings.volume >= 0) {
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, settings.volume * max / 100, 0) }
    }
    if (settings.sidebar && Settings.canDrawOverlays(context)) SidebarService.start(context, pkg)
    launchGame(context, store, pkg)
    Splash.show(context, store.accentColor.toArgb())
}

@Composable
fun Toggle(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(on, change)
    }
}

/** The choices shared by the pre-launch window and the defaults in Settings. */
@Composable
fun LaunchChoices(value: LaunchSettings, change: (LaunchSettings) -> Unit) {
    val context = LocalContext.current
    Toggle("Game sidebar", value.sidebar) { change(value.copy(sidebar = it)) }
    if (value.sidebar && !Settings.canDrawOverlays(context)) {
        TextButton({
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
            )
        }) { Text("Allow \"Display over other apps\" to use it") }
    }
    Toggle("RAM graph", value.ram) { change(value.copy(ram = it)) }
    Toggle("CPU clock graph", value.cpu) { change(value.copy(cpu = it)) }
    Toggle("Ping graph (to 1.1.1.1)", value.ping) { change(value.copy(ping = it)) }
    Toggle("Battery temperature graph", value.temp) { change(value.copy(temp = it)) }

    Toggle("Set media volume", value.volume >= 0) { change(value.copy(volume = if (it) 60 else -1)) }
    if (value.volume >= 0) {
        Slider(value.volume / 100f, { change(value.copy(volume = (it * 100).toInt())) })
    }
    Toggle("Set brightness (needs sidebar)", value.brightness >= 0) {
        change(value.copy(brightness = if (it) 70 else -1))
    }
    if (value.brightness >= 0) {
        Slider(value.brightness / 100f, { change(value.copy(brightness = (it * 100).toInt())) })
        if (!Settings.System.canWrite(context)) {
            TextButton({
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")),
                )
            }) { Text("Allow changing system settings") }
        }
    }
    Toggle("Do Not Disturb (needs sidebar)", value.quiet) {
        change(value.copy(quiet = it))
        val notifications = context.getSystemService(android.app.NotificationManager::class.java)
        if (it && !notifications.isNotificationPolicyAccessGranted) {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
    }
}

@Composable
fun LaunchDialog(app: AppEntry, store: Store, close: () -> Unit) {
    val context = LocalContext.current
    var value by remember { mutableStateOf(LaunchSettings.load(context, app.pkg)) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(store.game(app.pkg).name.ifBlank { app.label }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LaunchChoices(value) { value = it }
                Toggle("Ask every time", value.ask) { value = value.copy(ask = it) }
            }
        },
        confirmButton = {
            Button({
                value.save(context, app.pkg)
                close()
                playGame(context, store, app)
            }, shape = TechShape) { Text("START") }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}
