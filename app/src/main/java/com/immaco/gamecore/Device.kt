package com.immaco.gamecore

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.Process

data class AppEntry(val pkg: String, val label: String, val isGame: Boolean, val icon: Drawable)

fun launchableApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filter { it.packageName != context.packageName }
        .map {
            @Suppress("DEPRECATION")
            val game = it.category == ApplicationInfo.CATEGORY_GAME || it.flags and ApplicationInfo.FLAG_IS_GAME != 0
            AppEntry(it.packageName, pm.getApplicationLabel(it).toString(), game, pm.getApplicationIcon(it))
        }
        .sortedBy { it.label.lowercase() }
}

fun hasUsageAccess(context: Context): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java)
    @Suppress("DEPRECATION")
    val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    return mode == AppOpsManager.MODE_ALLOWED
}

/** Foreground time per package over the last 7 days, from Android's usage events. */
fun playtime(context: Context): Map<String, Long> {
    if (!hasUsageAccess(context)) return emptyMap()
    val usage = context.getSystemService(UsageStatsManager::class.java)
    val now = System.currentTimeMillis()
    val events = usage.queryEvents(now - 7L * 24 * 3600 * 1000, now)
    val event = UsageEvents.Event()
    val open = HashMap<String, Long>()
    val total = HashMap<String, Long>()
    while (events.hasNextEvent()) {
        events.getNextEvent(event)
        val key = event.packageName + "/" + event.className
        @Suppress("DEPRECATION")
        when (event.eventType) {
            UsageEvents.Event.MOVE_TO_FOREGROUND -> open[key] = event.timeStamp
            UsageEvents.Event.MOVE_TO_BACKGROUND -> open.remove(key)?.let {
                total.merge(event.packageName, event.timeStamp - it, Long::plus)
            }
        }
    }
    return total
}

/** Readings shown in the header: both come straight from Android. */
fun deviceStatus(context: Context): String {
    val memory = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
    val used = (memory.totalMem - memory.availMem) / 1_073_741_824.0
    val total = memory.totalMem / 1_073_741_824.0
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val percent = if (level >= 0 && scale > 0) "${level * 100 / scale}%" else "n/a"
    return "RAM %.1f / %.1f GB   Battery %s".format(used, total, percent)
}
