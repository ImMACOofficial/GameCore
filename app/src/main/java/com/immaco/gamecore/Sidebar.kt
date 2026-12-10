package com.immaco.gamecore

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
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
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.concurrent.thread

/** Spinning ring gauge. */
private class Gauge(context: Context, private val title: String, private val accent: Int) : View(context) {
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
        paint.color = accent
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

private class Graph(context: Context, private val title: String, private val unit: String, private val accent: Int) : View(context) {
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
        paint.color = accent
        canvas.drawPath(path, paint)
    }
}

class SidebarService : Service() {
    private lateinit var windows: WindowManager
    private var handle: View? = null
    private var panel: View? = null
    private var space: GameSpace? = null
    private var smallPanel = false
    private var oldRotation: Int? = null
    private var game = ""
    private var value = LaunchSettings()
    private var oldBrightness: Pair<Int, Int>? = null
    private var oldFilter: Int? = null
    private var ticks = 0
    private lateinit var layout: SidebarLayout
    private var accent = Color.rgb(255, 45, 85)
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
        layout = SidebarLayout(this)
        accent = Store(this).accentColor.toArgb()
        if (value.brightness >= 0) brightness(value.brightness)
        if (value.quiet) quiet(true)
        showHandle()
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_NOT_STICKY
    }

    private fun screenWidth() = resources.displayMetrics.widthPixels
    private fun screenHeight() = resources.displayMetrics.heightPixels

    private fun params(width: Int, height: Int) = WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun box(fill: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(dp(1), stroke)
        cornerRadius = dp(14).toFloat()
    }

    private fun tint(alpha: Int) = Color.argb(alpha, Color.red(accent), Color.green(accent), Color.blue(accent))

    /** Reports finger movement since the touch began; a touch that barely moves is a tap. */
    private fun drag(view: View, begin: () -> Unit, move: (Int, Int) -> Unit, end: (Boolean) -> Unit) {
        var x = 0f
        var y = 0f
        var moved = false
        view.setOnTouchListener { _, event ->
            val dx = (event.rawX - x).toInt()
            val dy = (event.rawY - y).toInt()
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    x = event.rawX
                    y = event.rawY
                    moved = false
                    begin()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) moved = true
                    if (moved) move(dx, dy)
                }
                MotionEvent.ACTION_UP -> end(moved)
                MotionEvent.ACTION_CANCEL -> end(true)
            }
            true
        }
    }

    private fun showHandle() {
        if (handle != null || panel != null) return
        val tab = View(this)
        tab.background = box(tint(190), Color.WHITE)
        tab.contentDescription = "Open game sidebar. Drag to move."
        val height = dp(90)
        val place = params(dp(18), height)
        place.x = if (layout.right) screenWidth() - dp(18) else 0
        place.y = ((screenHeight() - height) * layout.handle).toInt()
        var startX = 0
        var startY = 0
        tab.setOnClickListener { openSidebar() }
        drag(tab, { startX = place.x; startY = place.y }, { dx, dy ->
            place.x = (startX + dx).coerceIn(0, screenWidth() - dp(18))
            place.y = (startY + dy).coerceIn(0, screenHeight() - height)
            windows.updateViewLayout(tab, place)
        }) { moved ->
            if (!moved) {
                tab.performClick()
            } else {
                // Snap to whichever edge is nearer.
                layout.right = place.x > screenWidth() / 2
                layout.handle = place.y.toFloat() / (screenHeight() - height).coerceAtLeast(1)
                layout.x = -1f
                place.x = if (layout.right) screenWidth() - dp(18) else 0
                windows.updateViewLayout(tab, place)
            }
        }
        windows.addView(tab, place)
        handle = tab
    }

    private fun label(text: String, size: Float = 11f) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(Color.WHITE)
        setPadding(0, dp(8), 0, dp(4))
    }

    private fun button(text: String, on: Boolean, click: (TextView) -> Unit) = label(text).apply {
        gravity = Gravity.CENTER
        setPadding(dp(4), dp(8), dp(4), dp(8))
        background = box(if (on) tint(150) else Color.argb(60, 255, 255, 255), accent)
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

    private fun removeHandle() {
        handle?.let { windows.removeView(it) }
        handle = null
    }

    /** Landscape gets the full game space; portrait, or the user's choice, gets the small panel. */
    private fun openSidebar() {
        if (layout.fullSpace && !smallPanel && screenWidth() > screenHeight()) showSpace() else showPanel()
    }

    private fun showSpace() {
        removeHandle()
        if (oldRotation == null) {
            oldRotation = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        }
        val next = GameSpace(
            this, game, accent,
            close = { hidePanel() },
            compact = {
                smallPanel = true
                hidePanel()
                openSidebar()
            },
            off = { stopSelf() },
            dnd = { value = value.copy(quiet = it); quiet(it) },
            brightness = { brightness(it) },
        )
        val view = next.build()
        val place = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        place.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        windows.addView(view, place)
        panel = view
        space = next
        update()
    }

    private fun showPanel() {
        handle?.let { windows.removeView(it) }
        handle = null
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(14))
        }
        val ram = Gauge(this, "RAM", accent)
        val temp = Gauge(this, "TEMP", accent)
        ramGauge = ram
        tempGauge = temp
        content.addView(LinearLayout(this).apply {
            addView(ram, LinearLayout.LayoutParams(0, dp(96), 1f))
            addView(temp, LinearLayout.LayoutParams(0, dp(96), 1f))
        })

        graphs.clear()
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refresh() {
            holder.removeAllViews()
            listOf(
                Triple(value.ram, "RAM", "%"), Triple(value.cpu, "CPU CLOCK", "MHz"),
                Triple(value.ping, "PING 1.1.1.1", "ms"), Triple(value.temp, "BATTERY TEMP", "C"),
            ).forEach { (on, name, unit) ->
                if (on) holder.addView(graphs.getOrPut(name) { Graph(this, name, unit, accent) }, LinearLayout.LayoutParams(-1, dp(48)))
            }
        }
        fun chip(name: String, on: Boolean, apply: (Boolean) -> LaunchSettings): TextView {
            var state = on
            return button(name, on) {
                state = !state
                value = apply(state)
                value.save(this, game)
                it.background = box(if (state) tint(150) else Color.argb(60, 255, 255, 255), accent)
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
                it.background = box(if (value.quiet) tint(150) else Color.argb(60, 255, 255, 255), accent)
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

        fun go(intent: Intent) {
            hidePanel()
            runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        fun locked() = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
        // Android settings as tiles, right under the readings.
        val tiles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tiles.addView(row(
            button("◔\nWi-Fi", false) {
                go(Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS))
            },
            button("ᛒ\nBluetooth", false) { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            button("⟳\nRotation", locked()) {
                if (!Settings.System.canWrite(this)) {
                    note.text = "Allow system settings in GameCore > Safety"
                } else {
                    if (oldRotation == null) oldRotation = if (locked()) 0 else 1
                    Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (locked()) 1 else 0)
                    it.background = box(if (locked()) tint(150) else Color.argb(60, 255, 255, 255), accent)
                }
            },
        ))
        tiles.addView(row(
            button("♫\nSound", false) { go(Intent(Settings.ACTION_SOUND_SETTINGS)) },
            button("☀\nDisplay", false) { go(Intent(Settings.ACTION_DISPLAY_SETTINGS)) },
            button("⚙\nAndroid", false) { go(Intent(Settings.ACTION_SETTINGS)) },
        ))
        content.addView(tiles, 1)

        val scroll = ScrollView(this)
        scroll.addView(content)

        val width = dp(layout.width).coerceAtMost(screenWidth())
        val height = (screenHeight() * layout.height / 100).coerceIn(dp(200).coerceAtMost(screenHeight()), screenHeight())
        val place = params(width, height)
        val defaultX = if (layout.right) screenWidth() - width else 0
        place.x = if (layout.x < 0) defaultX else ((screenWidth() - width) * layout.x).toInt()
        place.y = ((screenHeight() - height) * layout.y).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = box(Color.argb(layout.opacity * 255 / 100, 12, 10, 18), accent)
        }
        val header = label("☰  GAMECORE  //  DRAG TO MOVE", 13f).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val grip = label("◢  DRAG TO RESIZE", 12f).apply {
            gravity = Gravity.END
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        var startX = 0
        var startY = 0
        drag(header, { startX = place.x; startY = place.y }, { dx, dy ->
            place.x = (startX + dx).coerceIn(0, (screenWidth() - place.width).coerceAtLeast(0))
            place.y = (startY + dy).coerceIn(0, (screenHeight() - place.height).coerceAtLeast(0))
            windows.updateViewLayout(root, place)
        }) {
            layout.x = place.x.toFloat() / (screenWidth() - place.width).coerceAtLeast(1)
            layout.y = place.y.toFloat() / (screenHeight() - place.height).coerceAtLeast(1)
        }
        drag(grip, { startX = place.width; startY = place.height }, { dx, dy ->
            place.width = (startX + dx).coerceIn(dp(220).coerceAtMost(screenWidth()), screenWidth())
            place.height = (startY + dy).coerceIn(dp(200).coerceAtMost(screenHeight()), screenHeight())
            windows.updateViewLayout(root, place)
        }) {
            layout.width = (place.width / resources.displayMetrics.density).toInt()
            layout.height = place.height * 100 / screenHeight()
        }
        root.addView(header, LinearLayout.LayoutParams(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(grip, LinearLayout.LayoutParams(-1, -2))
        root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                hidePanel()
                true
            } else {
                false
            }
        }
        windows.addView(root, place)
        animateIn(root, width)
        panel = root
        update()
    }

    private fun animateIn(view: View, width: Int) {
        val settings = getSharedPreferences("gamecore", Context.MODE_PRIVATE)
        val level = settings.getInt("animation", 2)
        if (level == 0) return
        val millis = (260 * listOf(1.6f, 1f, 0.6f)[settings.getInt("speed", 1)]).toLong()
        val from = if (layout.right) 1f else -1f
        view.alpha = 0f
        if (level >= 2) view.translationX = from * width * 0.5f
        if (level >= 3) {
            view.cameraDistance = 12000f * resources.displayMetrics.density
            view.rotationY = -from * if (level == 4) 75f else 40f
        }
        view.animate().alpha(1f).translationX(0f).rotationY(0f).setDuration(millis).start()
    }

    private fun hidePanel() {
        panel?.let { windows.removeView(it) }
        panel = null
        space = null
        ramGauge = null
        tempGauge = null
        graphs.clear()
        showHandle()
    }

    /** Rotating the phone redraws the tab or panel inside the new screen size. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val open = panel != null
        if (handle == null && !open) return
        handle?.let { windows.removeView(it) }
        handle = null
        panel?.let { windows.removeView(it) }
        panel = null
        space = null
        graphs.clear()
        if (open) openSidebar() else showHandle()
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
        space?.update(ping)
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
        oldRotation?.let {
            if (Settings.System.canWrite(this)) Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, it)
        }
        GameSpace.reset(this)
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
