package com.immaco.gamecore

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.concurrent.thread

private val RED = Color.rgb(255, 45, 85)

/** Spinning ring gauge. */
private class Gauge(context: Context, private val title: String) : View(context) {
    var fraction = 0f
    var text = "..."
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val radius = minOf(width, height) / 2f - 8 * d
        val box = RectF(width / 2f - radius, height / 2f - radius, width / 2f + radius, height / 2f + radius)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 7 * d
        paint.color = Color.argb(50, 255, 255, 255)
        canvas.drawArc(box, 135f, 270f, false, paint)
        paint.color = RED
        canvas.drawArc(box, 135f, 270f * fraction.coerceIn(0f, 1f), false, paint)
        paint.strokeWidth = 2 * d
        val spin = (System.currentTimeMillis() % 6000) * 0.06f
        box.inset(-6 * d, -6 * d)
        for (i in 0 until 3) canvas.drawArc(box, spin + i * 120, 40f, false, paint)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.WHITE
        paint.textSize = 17 * d
        paint.isFakeBoldText = true
        canvas.drawText(text, width / 2f, height / 2f + 4 * d, paint)
        paint.isFakeBoldText = false
        paint.textSize = 10 * d
        paint.color = Color.LTGRAY
        canvas.drawText(title, width / 2f, height / 2f + 20 * d, paint)
        postInvalidateDelayed(33)
    }
}

private class Graph(context: Context, private val title: String, private val unit: String) : View(context) {
    private val values = ArrayDeque<Float>()
    private var missing = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun add(value: Float?) {
        missing = value == null
        if (value != null) {
            values.addLast(value)
            if (values.size > 60) values.removeFirst()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        paint.style = Paint.Style.FILL
        paint.color = Color.LTGRAY
        paint.textSize = 11 * d
        val now = if (missing || values.isEmpty()) "n/a" else "%.0f %s".format(values.last(), unit)
        canvas.drawText("$title   $now", 0f, 13 * d, paint)
        if (values.size < 2) return
        val low = values.minOrNull() ?: 0f
        val range = ((values.maxOrNull() ?: 1f) - low).coerceAtLeast(1f)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = width * i / 59f
            val y = height - 3 * d - (v - low) / range * (height - 22 * d)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * d
        paint.color = RED
        canvas.drawPath(path, paint)
    }
}

class SidebarService : Service() {
    private lateinit var windows: WindowManager
    private var handle: View? = null
    private var panel: View? = null
    private var game = ""
    private var value = LaunchSettings()
    private var oldBrightness: Pair<Int, Int>? = null
    private var oldFilter: Int? = null
    private var ticks = 0
    private var ping: Float? = null
    private val handler = Handler(Looper.getMainLooper())
    private var ramGauge: Gauge? = null
    private var tempGauge: Gauge? = null
    private val graphs = HashMap<String, Graph>()

    private val tick = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        windows = getSystemService(WindowManager::class.java)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("sidebar", "Game sidebar", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, "sidebar")
            .setSmallIcon(R.drawable.ic_mono)
            .setContentTitle("GameCore sidebar is on")
            .setContentText("Open GameCore to turn it off")
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
        if (intent == null || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        game = intent.getStringExtra("game") ?: LaunchSettings.DEFAULT
        value = LaunchSettings.load(this, game)
        if (value.brightness >= 0) brightness(value.brightness)
        if (value.quiet) quiet(true)
        showHandle()
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_NOT_STICKY
    }

    private fun params(width: Int, height: Int) = WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }

    private fun box(fill: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadii = floatArrayOf(0f, 0f, dp(18).toFloat(), dp(18).toFloat(), 0f, 0f, dp(18).toFloat(), dp(18).toFloat())
    }

    private fun showHandle() {
        if (handle != null || panel != null) return
        val tab = View(this)
        tab.background = box(Color.argb(190, 255, 45, 85), Color.WHITE)
        tab.contentDescription = "Open game sidebar"
        tab.setOnClickListener { showPanel() }
        windows.addView(tab, params(dp(14), dp(90)))
        handle = tab
    }

    private fun label(text: String, size: Float = 13f) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(Color.WHITE)
        setPadding(0, dp(8), 0, dp(4))
    }

    private fun button(text: String, on: Boolean, click: (TextView) -> Unit) = label(text).apply {
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(11), dp(6), dp(11))
        background = box(if (on) Color.argb(150, 255, 45, 85) else Color.argb(60, 255, 255, 255), RED)
        setOnClickListener { click(this) }
    }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        views.forEach {
            addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }
    }

    private fun slider(percent: Int, change: (Int) -> Unit) = SeekBar(this).apply {
        max = 100
        progress = percent
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) change(p) }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
    }

    private fun showPanel() {
        handle?.let { windows.removeView(it) }
        handle = null
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(14))
        }
        content.addView(label("GAMECORE  //  GAME SPACE", 14f))
        val ram = Gauge(this, "RAM USED")
        val temp = Gauge(this, "BATTERY TEMP")
        ramGauge = ram
        tempGauge = temp
        content.addView(LinearLayout(this).apply {
            addView(ram, LinearLayout.LayoutParams(0, dp(120), 1f))
            addView(temp, LinearLayout.LayoutParams(0, dp(120), 1f))
        })

        graphs.clear()
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refresh() {
            holder.removeAllViews()
            listOf(
                Triple(value.ram, "RAM", "%"), Triple(value.cpu, "CPU CLOCK", "MHz"),
                Triple(value.ping, "PING 1.1.1.1", "ms"), Triple(value.temp, "BATTERY TEMP", "C"),
            ).forEach { (on, name, unit) ->
                if (on) holder.addView(graphs.getOrPut(name) { Graph(this, name, unit) }, LinearLayout.LayoutParams(-1, dp(64)))
            }
        }
        fun chip(name: String, on: Boolean, apply: (Boolean) -> LaunchSettings): TextView {
            var state = on
            return button(name, on) {
                state = !state
                value = apply(state)
                value.save(this, game)
                it.background = box(if (state) Color.argb(150, 255, 45, 85) else Color.argb(60, 255, 255, 255), RED)
                refresh()
            }
        }
        content.addView(row(
            chip("RAM", value.ram) { value.copy(ram = it) },
            chip("CPU", value.cpu) { value.copy(cpu = it) },
            chip("PING", value.ping) { value.copy(ping = it) },
            chip("TEMP", value.temp) { value.copy(temp = it) },
        ))
        refresh()
        content.addView(holder)

        val audio = getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        content.addView(label("VOLUME"))
        content.addView(slider(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max) {
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it * max / 100, 0) }
        })
        content.addView(label("BRIGHTNESS"))
        if (Settings.System.canWrite(this)) {
            val current = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            content.addView(slider((current * 100 / 255).coerceIn(0, 100)) { brightness(it) })
        } else {
            content.addView(label("Allow it in GameCore > Safety", 11f))
        }

        val note = label("", 11f)
        val notifications = getSystemService(NotificationManager::class.java)
        val dnd = button("DO NOT DISTURB", value.quiet) {
            if (!notifications.isNotificationPolicyAccessGranted) {
                note.text = "Allow Do Not Disturb access in GameCore > Safety"
            } else {
                value = value.copy(quiet = !value.quiet)
                value.save(this, game)
                quiet(value.quiet)
                it.background = box(if (value.quiet) Color.argb(150, 255, 45, 85) else Color.argb(60, 255, 255, 255), RED)
            }
        }
        val clear = button(if (Stats.canClearMemory) "MEMORY CLEAR" else "CLEAR: BLOCKED", false) {
            note.text = "Working..."
            thread {
                val result = Stats.clearMemory(applicationContext)
                handler.post { note.text = result }
            }
        }
        content.addView(row(dnd, clear))
        content.addView(note)
        content.addView(row(
            button("HIDE", false) { hidePanel() },
            button("TURN OFF", false) { stopSelf() },
        ))

        val scroll = ScrollView(this)
        scroll.background = box(Color.argb(236, 12, 10, 18), RED)
        scroll.addView(content)
        scroll.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                hidePanel()
                true
            } else {
                false
            }
        }
        windows.addView(scroll, params(dp(300), WindowManager.LayoutParams.MATCH_PARENT))
        scroll.translationX = -dp(300).toFloat()
        scroll.animate().translationX(0f).setDuration(220).start()
        panel = scroll
        update()
    }

    private fun hidePanel() {
        panel?.let { windows.removeView(it) }
        panel = null
        graphs.clear()
        showHandle()
    }

    private fun update() {
        ticks++
        if (value.ping && ticks % 3 == 0) thread { ping = Stats.pingMillis() }
        val ram = Stats.ramPercent(this)
        val temp = Stats.batteryTemperature(this)
        ramGauge?.let { it.fraction = ram / 100f; it.text = "%.0f%%".format(ram) }
        tempGauge?.let {
            it.fraction = (temp ?: 0f) / 60f
            it.text = if (temp == null) "n/a" else "%.1f C".format(temp)
        }
        graphs["RAM"]?.add(ram)
        graphs["CPU CLOCK"]?.add(Stats.cpuMhz())
        graphs["PING 1.1.1.1"]?.add(ping)
        graphs["BATTERY TEMP"]?.add(temp)
    }

    private fun brightness(percent: Int) {
        if (!Settings.System.canWrite(this)) return
        if (oldBrightness == null) {
            oldBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 1) to
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, (percent * 255 / 100).coerceAtLeast(5))
    }

    private fun quiet(on: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.isNotificationPolicyAccessGranted) return
        if (oldFilter == null) oldFilter = manager.currentInterruptionFilter
        manager.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
        )
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        handle?.let { windows.removeView(it) }
        panel?.let { windows.removeView(it) }
        oldBrightness?.let { (mode, level) ->
            if (Settings.System.canWrite(this)) {
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
            }
        }
        oldFilter?.let {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.isNotificationPolicyAccessGranted) manager.setInterruptionFilter(it)
        }
        super.onDestroy()
    }

    companion object {
        fun start(context: Context, game: String) {
            context.startForegroundService(Intent(context, SidebarService::class.java).putExtra("game", game))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SidebarService::class.java))
        }
    }
}
