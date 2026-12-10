package com.immaco.gamecore

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.TrafficStats
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** The two slanted side wings behind the controls. The middle stays clear so the game shows. */
private class Wings(context: Context, private val accent: Int, private val reach: Float, private val alphaPercent: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        for (side in 0..1) {
            canvas.save()
            if (side == 1) canvas.scale(-1f, 1f, w / 2, 0f)
            val wing = Path().apply {
                moveTo(0f, 0f)
                lineTo(reach + 36 * d, 0f)
                lineTo(reach - 28 * d, h / 2)
                lineTo(reach + 36 * d, h)
                lineTo(0f, h)
                close()
            }
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                0f, 0f, reach, 0f,
                Color.argb(alphaPercent * 255 / 100, 8, 8, 12), Color.argb(alphaPercent * 200 / 100, 22, 14, 22),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(wing, paint)
            paint.shader = null
            val edge = Path().apply {
                moveTo(reach + 36 * d, 0f)
                lineTo(reach - 28 * d, h / 2)
                lineTo(reach + 36 * d, h)
            }
            paint.style = Paint.Style.STROKE
            // A wide faint line under a thin bright one reads as a glow.
            paint.color = accent
            paint.alpha = 60
            paint.strokeWidth = 12 * d
            canvas.drawPath(edge, paint)
            paint.alpha = 255
            paint.strokeWidth = 2 * d
            canvas.drawPath(edge, paint)
            // Tick marks along the lower edge.
            paint.color = Color.argb(120, 255, 255, 255)
            paint.strokeWidth = 4 * d
            for (i in 1..8) {
                val y = h / 2 + i * h / 20
                val x = reach - 28 * d + 64 * d * (y - h / 2) / (h / 2)
                canvas.drawLine(x + 6 * d, y, x + 22 * d, y, paint)
            }
            canvas.restore()
        }
    }
}

/** A big number floating over spinning, tilted rings. */
private class Dial(context: Context, private val title: String, private val accent: Int) : View(context) {
    var fraction = 0f
    var number = "..."
    var unit = ""
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val s = w / 150f
        val spin = (SystemClock.uptimeMillis() % 6000) * 0.06f
        paint.style = Paint.Style.STROKE
        for (i in 2 downTo 0) {
            val rx = (38 + i * 13) * s
            val ry = rx * 0.34f
            val cy = h * 0.68f + i * 3 * s
            val oval = RectF(w / 2 - rx, cy - ry, w / 2 + rx, cy + ry)
            paint.strokeWidth = (7 - i * 2) * s
            paint.color = Color.argb(160, 0, 0, 0)
            oval.offset(0f, 5 * s)
            canvas.drawOval(oval, paint)
            oval.offset(0f, -5 * s)
            paint.color = Color.argb(55, 255, 255, 255)
            canvas.drawOval(oval, paint)
            paint.color = accent
            for (arc in 0 until 2) canvas.drawArc(oval, spin * (i + 1) + arc * 180, 40f + 80f * fraction.coerceIn(0f, 1f), false, paint)
        }
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        paint.color = Color.WHITE
        paint.textSize = 30 * s
        paint.setShadowLayer(10 * s, 0f, 3 * s, accent)
        canvas.drawText(number, w / 2, h * 0.30f, paint)
        paint.clearShadowLayer()
        paint.isFakeBoldText = false
        paint.textSize = 11 * s
        paint.color = Color.LTGRAY
        canvas.drawText(unit, w / 2, h * 0.43f, paint)
        paint.color = accent
        canvas.drawText(title, w / 2, h * 0.96f, paint)
        postInvalidateDelayed(33)
    }
}

private class Crosshair(context: Context, private val accent: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        paint.color = accent
        paint.strokeWidth = width / 14f
        for ((x, y) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) {
            canvas.drawLine(c + x * c * 0.3f, c + y * c * 0.3f, c + x * c, c + y * c, paint)
        }
        canvas.drawCircle(c, c, width / 18f, paint)
    }
}

/**
 * The full-screen landscape game space. The service owns the window; this builds what is in it
 * and keeps it up to date.
 */
class GameSpace(
    private val context: Context,
    private val game: String,
    private val accent: Int,
    private val close: () -> Unit,
    private val compact: () -> Unit,
    private val off: () -> Unit,
    private val dnd: (Boolean) -> Unit,
    private val brightness: (Int) -> Unit,
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val layout = SidebarLayout(context)
    private val metrics = context.resources.displayMetrics
    private var scale = 1f
    private var cpu: Dial? = null
    private var temp: Dial? = null
    private var status: TextView? = null
    private var timer: TextView? = null
    private var graphs: TextView? = null
    private var lastBytes = -1L
    private var holdUntil = 0L

    private fun dp(v: Int) = (v * metrics.density * scale).toInt()

    private fun round(fill: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
    }

    private fun text(value: String, size: Float) = TextView(context).apply {
        text = value
        textSize = size * scale
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
    }

    private fun fill(on: Boolean) =
        if (on) Color.argb(200, Color.red(accent) / 2, Color.green(accent) / 2, Color.blue(accent) / 2)
        else Color.argb(170, 58, 58, 66)

    private fun tile(symbol: String, name: String, on: Boolean, click: (TextView) -> Unit) =
        text("$symbol\n$name", 11f).apply {
            background = round(fill(on), 12)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            minHeight = dp(54)
            setOnClickListener { click(this) }
        }

    private fun column(views: List<View>) = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            views.forEach {
                addView(it, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
        })
    }

    private fun slider(name: String, percent: Int, change: (Int) -> Unit) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(text(name, 10f))
        addView(SeekBar(context).apply {
            max = 100
            progress = percent
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) change(p) }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })
    }

    private fun open(intent: Intent) {
        close()
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun note(message: String) {
        status?.text = message
        holdUntil = SystemClock.elapsedRealtime() + 4000
    }

    fun build(): View {
        val wide = metrics.widthPixels / metrics.density
        val tall = metrics.heightPixels / metrics.density
        scale = minOf(1f, wide / 780f, tall / 360f) * 0.86f * layout.scale / 100f
        val value = LaunchSettings.load(context, game)
        val root = FrameLayout(context)
        root.addView(Wings(context, accent, dp(256).toFloat(), layout.opacity), FrameLayout.LayoutParams(-1, -1))
        // Tapping the clear middle closes the game space.
        root.setOnClickListener { close() }

        // Top: GameCore, Android settings and shortcuts to a few everyday apps.
        val top = LinearLayout(context)
        fun circle(view: View) {
            view.background = round(Color.argb(210, 40, 40, 48), 24)
            top.addView(view, LinearLayout.LayoutParams(dp(44), dp(44)).apply { setMargins(dp(5), 0, dp(5), 0) })
        }
        circle(text("⌂", 20f).apply {
            contentDescription = "Back to GameCore"
            setOnClickListener { open(Intent(context, MainActivity::class.java)) }
        })
        circle(text("⚙", 20f).apply {
            contentDescription = "Android settings"
            setOnClickListener { open(Intent(Settings.ACTION_SETTINGS)) }
        })
        val packages = context.packageManager
        listOf("com.android.chrome", "com.google.android.youtube", "com.facebook.katana", "com.google.android.gm", "com.discord")
            .mapNotNull { name -> packages.getLaunchIntentForPackage(name)?.let { name to it } }
            .take(3)
            .forEach { (name, intent) ->
                circle(ImageView(context).apply {
                    setImageDrawable(packages.getApplicationIcon(name))
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    contentDescription = packages.getApplicationLabel(packages.getApplicationInfo(name, 0))
                    setOnClickListener { open(intent) }
                })
            }
        circle(text("✕", 18f).apply {
            contentDescription = "Close game space"
            setOnClickListener { close() }
        })
        root.addView(top, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(6) })

        // Far left: tools.
        val graphView = text("", 12f).apply {
            background = round(Color.argb(200, 10, 10, 14), 12)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            visibility = View.GONE
        }
        graphs = graphView
        val tools = column(listOf(
            tile("≡", "Live readings", false) { view ->
                val show = graphView.visibility != View.VISIBLE
                graphView.visibility = if (show) View.VISIBLE else View.GONE
                view.background = round(fill(show), 12)
            },
            tile("⏱", "Timer", timerStart > 0) { view ->
                timerStart = if (timerStart > 0) 0 else SystemClock.elapsedRealtime()
                view.background = round(fill(timerStart > 0), 12)
                if (timerStart == 0L) view.text = "⏱\nTimer"
            }.also { timer = it },
            tile("⌖", "Crosshair", crosshair != null) { view ->
                toggleCrosshair()
                view.background = round(fill(crosshair != null), 12)
            },
            tile("▤", "Small panel", false) { compact() },
            tile("⏻", "Turn off", false) { off() },
        ))

        // Gauges, each with a button and a slider under it.
        val cpuDial = Dial(context, "CPU", accent)
        cpu = cpuDial
        val tempDial = Dial(context, "BATTERY TEMP", accent)
        temp = tempDial
        val audio = context.getSystemService(AudioManager::class.java)
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val canWrite = Settings.System.canWrite(context)
        val light = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        fun pill(label: String, click: () -> Unit) = text(label, 12f).apply {
            background = round(fill(true), 10)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { click() }
        }
        fun gauge(dial: Dial, below: View, control: View) = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(dial, LinearLayout.LayoutParams(dp(140), dp(140)))
            addView(below, LinearLayout.LayoutParams(dp(130), -2))
            addView(control, LinearLayout.LayoutParams(dp(140), -2))
        }
        val clear = pill(if (Stats.canClearMemory) "BOOST RAM" else "RAM: ANDROID LOCKED") {
            note("Working...")
            thread {
                val result = Stats.clearMemory(context.applicationContext)
                status?.post { note(result) }
            }
        }
        val bright = slider("BRIGHTNESS", (light * 100 / 255).coerceIn(0, 100)) {
            if (canWrite) brightness(it) else note("Allow brightness in GameCore > Safety")
        }
        val volume = slider("VOLUME", audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / maxVolume) {
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it * maxVolume / 100, 0) }
        }
        val notifications = context.getSystemService(NotificationManager::class.java)
        var quiet = value.quiet
        val noise = pill(if (quiet) "DO NOT DISTURB" else "NORMAL ALERTS") {}
        noise.setOnClickListener {
            if (!notifications.isNotificationPolicyAccessGranted) {
                note("Allow Do Not Disturb in GameCore > Safety")
            } else {
                quiet = !quiet
                LaunchSettings.load(context, game).copy(quiet = quiet).save(context, game)
                dnd(quiet)
                noise.text = if (quiet) "DO NOT DISTURB" else "NORMAL ALERTS"
            }
        }

        // Far right: system switches.
        val resolver = context.contentResolver
        fun locked() = Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
        val switches = listOf(
            tile("◔", "Wi-Fi", false) {
                open(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
            },
            tile("ᛒ", "Bluetooth", false) { open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            tile("⟳", "Rotation lock", locked()) { view ->
                if (!canWrite) {
                    note("Allow system settings in GameCore > Safety")
                } else {
                    Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, if (locked()) 1 else 0)
                    view.background = round(fill(locked()), 12)
                }
            },
            tile("♫", "Sound", false) { open(Intent(Settings.ACTION_SOUND_SETTINGS)) },
            tile("☀", "Display", false) { open(Intent(Settings.ACTION_DISPLAY_SETTINGS)) },
            tile("⚡", "Battery", false) { open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) },
        )
        val grid = column(switches.chunked(2).map { pair ->
            LinearLayout(context).apply {
                pair.forEach {
                    addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), 0, dp(2), 0) })
                }
            }
        })

        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(tools, LinearLayout.LayoutParams(dp(96), -2))
        row.addView(gauge(cpuDial, clear, bright), LinearLayout.LayoutParams(dp(150), -2))
        row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(gauge(tempDial, noise, volume), LinearLayout.LayoutParams(dp(150), -2))
        row.addView(grid, LinearLayout.LayoutParams(dp(146), -2))
        root.addView(row, FrameLayout.LayoutParams(-1, -1).apply {
            setMargins(dp(8), dp(52), dp(8), dp(8))
        })

        root.addView(graphView, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val bar = text("GAMECORE", 12f).apply {
            background = round(Color.argb(200, 10, 10, 14), 16)
            setPadding(dp(16), dp(6), dp(16), dp(6))
        }
        status = bar
        root.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(8) })

        animateIn(root, tools, grid)
        flipIn(switches)
        return root
    }

    private fun animateIn(root: View, left: View, right: View) {
        val settings = context.getSharedPreferences("gamecore", Context.MODE_PRIVATE)
        val level = settings.getInt("animation", 2)
        if (level == 0) return
        val millis = (320 * listOf(1.6f, 1f, 0.6f)[settings.getInt("speed", 1)]).toLong()
        root.alpha = 0f
        root.animate().alpha(1f).setDuration(millis).start()
        if (level < 2) return
        listOf(left to -1f, right to 1f).forEach { (view, from) ->
            view.translationX = from * dp(160)
            if (level >= 3) {
                view.cameraDistance = 12000f * metrics.density
                view.rotationY = from * if (level == 4) -80f else -45f
            }
            view.animate().translationX(0f).rotationY(0f).setDuration(millis * 2).start()
        }
    }

    /** The setting tiles flip into place one after another. */
    private fun flipIn(tiles: List<View>) {
        val settings = context.getSharedPreferences("gamecore", Context.MODE_PRIVATE)
        if (settings.getInt("animation", 2) < 2) return
        val speed = listOf(1.6f, 1f, 0.6f)[settings.getInt("speed", 1)]
        tiles.forEachIndexed { i, view ->
            view.cameraDistance = 12000f * metrics.density
            view.rotationX = -90f
            view.alpha = 0f
            view.animate().rotationX(0f).alpha(1f)
                .setStartDelay((i * 55 * speed).toLong()).setDuration((300 * speed).toLong()).start()
        }
    }

    /** Called once a second while the game space is open. */
    fun update(ping: Float?) {
        val mhz = Stats.cpuMhz()
        cpu?.let {
            it.number = if (mhz == null) "n/a" else "%.2f".format(mhz / 1000f)
            it.unit = "GHz"
            it.fraction = (mhz ?: 0f) / 3000f
        }
        val heat = Stats.batteryTemperature(context)
        temp?.let {
            it.number = if (heat == null) "n/a" else "%.1f".format(heat)
            it.unit = "°C"
            it.fraction = (heat ?: 0f) / 60f
        }
        if (timerStart > 0) {
            val seconds = (SystemClock.elapsedRealtime() - timerStart) / 1000
            timer?.text = "⏱\n%d:%02d".format(seconds / 60, seconds % 60)
        }
        val bytes = TrafficStats.getTotalRxBytes()
        val speed = if (lastBytes >= 0 && bytes >= lastBytes) "%.2f MB/s".format((bytes - lastBytes) / 1_048_576.0) else "-- MB/s"
        lastBytes = bytes
        val ram = Stats.ramPercent(context)
        val battery = Stats.batteryPercent(context)?.let { "%.0f%%".format(it) } ?: "n/a"
        val clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        // A message from a button stays readable for a few seconds.
        if (SystemClock.elapsedRealtime() > holdUntil) status?.text = "GAMECORE   $clock   Battery $battery   Down $speed"
        graphs?.text = "RAM used  %.0f%%\nPing  %s".format(ram, if (ping == null) "n/a" else "%.0f ms".format(ping))
    }

    private fun toggleCrosshair() {
        val old = crosshair
        if (old != null) {
            removeCrosshair(context)
            return
        }
        val view = Crosshair(context, accent)
        val side = (28 * metrics.density).toInt()
        // Not touchable, so every tap still reaches the game.
        val place = WindowManager.LayoutParams(
            side, side, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        )
        // Android only lets touches through an overlay that is partly see-through.
        place.alpha = 0.8f
        windows.addView(view, place)
        crosshair = view
    }

    companion object {
        private var crosshair: View? = null
        private var timerStart = 0L

        fun removeCrosshair(context: Context) {
            crosshair?.let { context.getSystemService(WindowManager::class.java).removeView(it) }
            crosshair = null
        }

        fun reset(context: Context) {
            removeCrosshair(context)
            timerStart = 0
        }
    }
}
