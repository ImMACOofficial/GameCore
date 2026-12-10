package com.immaco.gamecore

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView

/** "GAMECORE" shown over the starting game for about a second, then flipped away. */
object Splash {
    private val handler = Handler(Looper.getMainLooper())

    fun show(context: Context, accent: Int) {
        if (!Settings.canDrawOverlays(context)) return
        val app = context.applicationContext
        // Give the game a moment to take the screen first.
        handler.postDelayed({ runCatching { add(app, accent) } }, 600)
    }

    private fun add(context: Context, accent: Int) {
        val windows = context.getSystemService(WindowManager::class.java)
        val settings = context.getSharedPreferences("gamecore", Context.MODE_PRIVATE)
        val animate = settings.getInt("animation", 2) > 0
        val density = context.resources.displayMetrics.density
        val badge = TextView(context).apply {
            text = "GAMECORE"
            textSize = 24f
            letterSpacing = 0.3f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setShadowLayer(14 * density, 0f, 0f, accent)
            setPadding((28 * density).toInt(), (12 * density).toInt(), (20 * density).toInt(), (12 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(225, 8, 9, 14))
                setStroke((2 * density).toInt(), accent)
                cornerRadius = 10 * density
            }
        }
        val root = FrameLayout(context)
        root.addView(badge, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val place = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        )
        // Android only lets touches through an overlay that is partly see-through.
        place.alpha = 0.8f
        windows.addView(root, place)
        val remove = Runnable { runCatching { windows.removeView(root) } }
        if (!animate) {
            handler.postDelayed(remove, 1200)
            return
        }
        badge.cameraDistance = 9000 * density
        badge.rotationX = -90f
        badge.alpha = 0f
        badge.scaleX = 0.6f
        badge.scaleY = 0.6f
        badge.animate().rotationX(0f).alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(420).setInterpolator(DecelerateInterpolator(2f)).start()
        handler.postDelayed({
            badge.animate().rotationY(90f).alpha(0f).scaleX(1.5f).scaleY(1.5f)
                .setDuration(450).withEndAction(remove).start()
        }, 1450)
        // In case the animation never ends, the window still goes away.
        handler.postDelayed(remove, 3000)
    }
}
