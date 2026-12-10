package com.immaco.gamecore

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Playtime of library games for each of the last 7 days; the last entry is today. */
private fun playByDay(context: Context, games: Set<String>): List<Long> {
    val days = LongArray(7)
    if (!hasUsageAccess(context)) return days.toList()
    val first = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, -6)
    }.timeInMillis
    val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(first, System.currentTimeMillis())
    val event = UsageEvents.Event()
    val open = HashMap<String, Long>()
    while (events.hasNextEvent()) {
        events.getNextEvent(event)
        if (event.packageName !in games) continue
        val key = event.packageName + "/" + event.className
        @Suppress("DEPRECATION")
        when (event.eventType) {
            UsageEvents.Event.MOVE_TO_FOREGROUND -> open[key] = event.timeStamp
            UsageEvents.Event.MOVE_TO_BACKGROUND -> open.remove(key)?.let {
                val day = ((it - first) / 86_400_000L).toInt().coerceIn(0, 6)
                days[day] += event.timeStamp - it
            }
        }
    }
    return days.toList()
}

private fun duration(ms: Long) = "${ms / 3_600_000}h ${ms / 60_000 % 60}m"

fun avatarFile(context: Context) = File(context.filesDir, "avatar")

@Composable
fun ProfileScreen(store: Store, apps: List<AppEntry>, resumes: Int, go: (Screen) -> Unit) = Page("Profile", go) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("profile", Context.MODE_PRIVATE) }
    var name by remember { mutableStateOf(prefs.getString("name", "") ?: "") }
    var version by remember { mutableStateOf(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    avatarFile(context).outputStream().use { input.copyTo(it) }
                }
            }
            version++
        }
    }
    val library = apps.filter {
        val d = store.game(it.pkg)
        (it.isGame || d.added) && !d.hidden
    }
    fun title(app: AppEntry) = store.game(app.pkg).name.ifBlank { app.label }
    val times = remember(resumes) { playtime(context) }
    val days = remember(resumes, library.size) { playByDay(context, library.map { it.pkg }.toSet()) }
    val usage = remember(resumes) { hasUsageAccess(context) }

    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val avatar = remember(version) { picture(avatarFile(context).path) }
            Box(
                Modifier.size(72.dp).clip(TechShape).background(MaterialTheme.colorScheme.primary)
                    .clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                contentAlignment = Alignment.Center,
            ) {
                if (avatar != null) Image(avatar, "Your picture", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Text(name.take(1).uppercase().ifEmpty { "P" }, style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(Modifier.width(16.dp))
            OutlinedTextField(
                name,
                {
                    name = it.take(20)
                    prefs.edit().putString("name", name.trim()).apply()
                },
                label = { Text("Player name") }, singleLine = true,
            )
        }
        Text("Tap the picture to change it.", style = MaterialTheme.typography.bodySmall)
    }
    Panel {
        Text("Your stats", fontWeight = FontWeight.Bold)
        Text("Games in library: ${library.size}")
        Text("Favourites: ${library.count { store.game(it.pkg).favorite }}")
        Text("Launches from GameCore: ${library.sumOf { store.game(it.pkg).launches }}")
        if (usage) Text("Played in the last 7 days: ${duration(library.sumOf { times[it.pkg] ?: 0L })}")
    }
    Panel {
        Text("Last 7 days", fontWeight = FontWeight.Bold)
        if (!usage) {
            Text("Turn on usage access to see playtime.")
            Button({ context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, shape = TechShape) { Text("Open settings") }
        } else {
            val accent = store.accentColor
            val most = (days.maxOrNull() ?: 0L).coerceAtLeast(1L)
            Canvas(Modifier.fillMaxWidth().height(100.dp)) {
                val slot = size.width / 7
                days.forEachIndexed { i, value ->
                    val tall = (size.height * value / most).coerceAtLeast(3f)
                    drawRect(accent, Offset(i * slot + slot * 0.2f, size.height - tall), Size(slot * 0.6f, tall))
                }
            }
            Text("Oldest on the left, today on the right. Best day: ${duration(days.maxOrNull() ?: 0L)}", style = MaterialTheme.typography.bodySmall)
        }
    }
    Panel {
        Text("Most played", fontWeight = FontWeight.Bold)
        val top = library.sortedByDescending { times[it.pkg] ?: store.game(it.pkg).launches.toLong() }.take(5)
        if (top.isEmpty()) Text("No games yet.")
        top.forEach { app ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, Modifier.size(28.dp))
                Text(title(app), Modifier.weight(1f).padding(horizontal = 10.dp))
                Text(if (usage) duration(times[app.pkg] ?: 0L) else "${store.game(app.pkg).launches} launches")
            }
        }
    }
    Panel {
        Text("Recently played", fontWeight = FontWeight.Bold)
        val recent = library.filter { store.game(it.pkg).lastPlayed > 0 }.sortedByDescending { store.game(it.pkg).lastPlayed }.take(5)
        if (recent.isEmpty()) Text("Nothing played from GameCore yet.")
        val format = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
        recent.forEach { Text("${title(it)}  ·  ${format.format(Date(store.game(it.pkg).lastPlayed))}") }
    }
    Panel {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val disk = StatFs(context.filesDir.path)
        Text("This phone", fontWeight = FontWeight.Bold)
        Text("${Build.MANUFACTURER} ${Build.MODEL}")
        Text("Android ${Build.VERSION.RELEASE}")
        Text("RAM %.1f GB".format(memory.totalMem / 1_073_741_824.0))
        Text("Free storage %.1f GB".format(disk.availableBytes / 1_073_741_824.0))
    }
}
