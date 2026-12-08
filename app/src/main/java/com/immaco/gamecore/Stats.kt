package com.immaco.gamecore

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/** Every reading is real. Anything the phone does not expose comes back as null. */
object Stats {
    private fun memory(context: Context): ActivityManager.MemoryInfo {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        return info
    }

    fun ramPercent(context: Context): Float = memory(context).let { 100f * (it.totalMem - it.availMem) / it.totalMem }

    private fun battery(context: Context, key: String): Int =
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(key, -1) ?: -1

    fun batteryPercent(context: Context): Float? =
        battery(context, BatteryManager.EXTRA_LEVEL).takeIf { it >= 0 }?.toFloat()

    fun batteryTemperature(context: Context): Float? =
        battery(context, BatteryManager.EXTRA_TEMPERATURE).takeIf { it > 0 }?.let { it / 10f }

    /** Average current clock of the cores the phone lets apps read. */
    fun cpuMhz(): Float? {
        val values = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { core ->
            runCatching {
                File("/sys/devices/system/cpu/cpu$core/cpufreq/scaling_cur_freq").readText().trim().toFloat() / 1000f
            }.getOrNull()
        }
        return if (values.isEmpty()) null else values.average().toFloat()
    }

    /** Time to open a connection to 1.1.1.1. Not the game server's ping. Call off the main thread. */
    fun pingMillis(): Float? = runCatching {
        val start = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress("1.1.1.1", 443), 1500) }
        (System.nanoTime() - start) / 1_000_000f
    }.getOrNull()

    val canClearMemory = Build.VERSION.SDK_INT < 34

    /** Android 13 and older only. Reports the measured change. Call off the main thread. */
    fun clearMemory(context: Context): String {
        if (!canClearMemory) return "Android 14 and newer do not let apps close other apps."
        val before = memory(context).availMem
        val manager = context.getSystemService(ActivityManager::class.java)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        context.packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .forEach { manager.killBackgroundProcesses(it) }
        Thread.sleep(800)
        val freed = (memory(context).availMem - before) / 1_048_576
        return if (freed > 0) "Free RAM went up by $freed MB." else "No extra RAM was freed."
    }
}
