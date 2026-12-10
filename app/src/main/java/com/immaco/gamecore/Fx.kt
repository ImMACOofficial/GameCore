package com.immaco.gamecore

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/*
 * Animation level sets how rich things look: 1 Low (small), 2 Medium, 3 High (3D and shadows),
 * 4 Extreme (more of everything). How fast they move is the separate speed setting.
 */

val LaunchStyles = listOf("None", "Portal", "Warp", "Cube", "Card flip")

/** Same "random" number for the same item on every frame. */
private fun noise(i: Int, k: Int): Float {
    val v = sin(i * 12.9898f + k * 78.233f) * 43758.547f
    return v - floor(v)
}

private val Corners = listOf(
    floatArrayOf(-1f, -1f, -1f), floatArrayOf(1f, -1f, -1f), floatArrayOf(1f, 1f, -1f), floatArrayOf(-1f, 1f, -1f),
    floatArrayOf(-1f, -1f, 1f), floatArrayOf(1f, -1f, 1f), floatArrayOf(1f, 1f, 1f), floatArrayOf(-1f, 1f, 1f),
)
private val Faces = listOf(
    intArrayOf(0, 1, 2, 3), intArrayOf(5, 4, 7, 6), intArrayOf(4, 0, 3, 7),
    intArrayOf(1, 5, 6, 2), intArrayOf(4, 5, 1, 0), intArrayOf(3, 2, 6, 7),
)

private fun turn(p: FloatArray, ax: Float, ay: Float): FloatArray {
    val x = p[0] * cos(ay) + p[2] * sin(ay)
    val z = -p[0] * sin(ay) + p[2] * cos(ay)
    val y = p[1] * cos(ax) - z * sin(ax)
    return floatArrayOf(x, y, p[1] * sin(ax) + z * cos(ax))
}

private fun DrawScope.shadow(centre: Offset, radius: Float, alpha: Float) {
    scale(1f, 0.25f, centre) {
        drawCircle(
            Brush.radialGradient(listOf(Color.Black.copy(alpha = alpha), Color.Transparent), centre, radius),
            radius, centre,
        )
    }
}

/** A lit cube in perspective: faces are drawn back to front and shaded by the angle to the light. */
fun DrawScope.cube(centre: Offset, half: Float, ax: Float, ay: Float, color: Color, alpha: Float = 1f, shadowed: Boolean = true) {
    if (shadowed) shadow(centre + Offset(0f, half * 2.1f), half * 1.8f, 0.6f * alpha)
    val points = Corners.map { turn(it, ax, ay) }
    val screen = points.map {
        val depth = 5f / (5f + it[2])
        Offset(centre.x + it[0] * half * depth, centre.y + it[1] * half * depth)
    }
    Faces.sortedByDescending { face -> face.sumOf { points[it][2].toDouble() } }.forEach { face ->
        // The middle of a face points the same way as the face itself.
        val nx = face.sumOf { points[it][0].toDouble() }.toFloat() / 4
        val ny = face.sumOf { points[it][1].toDouble() }.toFloat() / 4
        val nz = face.sumOf { points[it][2].toDouble() }.toFloat() / 4
        val light = (-0.4f * nx - 0.6f * ny - 0.7f * nz).coerceIn(0f, 1f)
        val path = Path().apply {
            moveTo(screen[face[0]].x, screen[face[0]].y)
            for (i in 1..3) lineTo(screen[face[i]].x, screen[face[i]].y)
            close()
        }
        drawPath(path, lerp(Color.Black, color, 0.25f + 0.75f * light), alpha = alpha)
        drawPath(path, Color.White, alpha = 0.25f * alpha, style = Stroke(1.5f))
    }
}

private fun DrawScope.glow(centre: Offset, radius: Float, color: Color, alpha: Float) {
    if (radius <= 0f) return
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), centre, radius), radius, centre)
}

/** A box with the game's icon on every side. */
private fun DrawScope.iconCube(icon: Bitmap, centre: Offset, half: Float, ax: Float, ay: Float, accent: Color, alpha: Float) {
    val points = Corners.map { turn(it, ax, ay) }
    val screen = points.map {
        val depth = 5f / (5f + it[2])
        Offset(centre.x + it[0] * half * depth, centre.y + it[1] * half * depth)
    }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    val matrix = android.graphics.Matrix()
    val pad = icon.width * 0.22f
    val source = floatArrayOf(
        -pad, -pad, icon.width + pad, -pad, icon.width + pad, icon.height + pad, -pad, icon.height + pad,
    )
    drawIntoCanvas { canvas ->
        Faces.sortedByDescending { face -> face.sumOf { points[it][2].toDouble() } }.forEach { face ->
            val a = screen[face[0]]
            val b = screen[face[1]]
            val c = screen[face[2]]
            // Only sides turned toward the viewer are drawn.
            if ((b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x) <= 0f) return@forEach
            val nz = face.sumOf { points[it][2].toDouble() }.toFloat() / 4
            val light = (-nz).coerceIn(0f, 1f)
            val target = FloatArray(8)
            face.forEachIndexed { i, corner ->
                target[i * 2] = screen[corner].x
                target[i * 2 + 1] = screen[corner].y
            }
            val path = android.graphics.Path().apply {
                moveTo(target[0], target[1])
                for (i in 1..3) lineTo(target[i * 2], target[i * 2 + 1])
                close()
            }
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = lerp(Color.Black, accent, 0.18f + 0.32f * light).copy(alpha = alpha).toArgb()
            canvas.nativeCanvas.drawPath(path, paint)
            matrix.setPolyToPoly(source, 0, target, 0, 4)
            paint.alpha = (alpha * 255).toInt()
            canvas.nativeCanvas.drawBitmap(icon, matrix, paint)
            paint.style = android.graphics.Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = accent.copy(alpha = alpha).toArgb()
            canvas.nativeCanvas.drawPath(path, paint)
        }
    }
}

/** The moving part of the app background. [time] is in seconds at normal speed. */
fun DrawScope.scenery(level: Int, time: Float, accent: Color, effect: Color) {
    val sweep = (time / 12f) % 1f
    val centre = (if (level == 0) 0.35f else sweep) * (size.width + size.height) - size.height / 2
    drawRect(
        Brush.linearGradient(
            listOf(Color.Transparent, accent.copy(alpha = 0.12f), Color.Transparent),
            start = Offset(centre - 400f, 0f), end = Offset(centre + 400f, 500f),
        ),
    )
    if (level == 2) {
        for (i in 0 until 24) {
            val y = size.height * (1f - (noise(i, 1) + time * (0.02f + 0.03f * noise(i, 2))) % 1f)
            drawCircle(effect.copy(alpha = 0.35f), 2f + 3f * noise(i, 3), Offset(size.width * noise(i, 4), y))
        }
    }
    if (level < 3) return

    // A floor that runs away to the horizon.
    val horizon = size.height * 0.62f
    val middle = size.width / 2
    glow(Offset(middle, horizon), size.width * 0.7f, accent, 0.28f)
    for (i in -10..10) {
        drawLine(accent.copy(alpha = 0.22f), Offset(middle + i * size.width * 0.02f, horizon), Offset(middle + i * size.width * 0.28f, size.height), 2f)
    }
    for (i in 0 until 12) {
        val near = ((i + time * 0.8f) % 12f) / 12f
        val y = horizon + (size.height - horizon) * near * near
        drawLine(accent.copy(alpha = 0.3f * near), Offset(0f, y), Offset(size.width, y), 2f)
    }
    if (level == 4) {
        for (i in 0 until 90) {
            val z = 1f - (noise(i, 5) + time * 0.07f) % 1f
            val reach = 0.12f / (z + 0.08f)
            val p = Offset(
                middle + (noise(i, 6) - 0.5f) * size.width * reach,
                horizon * 0.6f + (noise(i, 7) - 0.5f) * size.height * reach,
            )
            drawCircle(effect.copy(alpha = (1f - z) * 0.8f), (1f - z) * 5f, p)
        }
    }
    val unit = size.minDimension
    for (i in 0 until if (level == 4) 9 else 4) {
        val bob = sin(time * 0.7f + i) * unit * 0.02f
        val p = Offset(size.width * noise(i, 8), size.height * (0.08f + 0.8f * noise(i, 9)) + bob)
        cube(
            p, unit * (0.018f + 0.032f * noise(i, 10)), time * 0.4f + i, time * 0.55f + i * 2,
            if (i % 2 == 0) accent else effect, alpha = 0.55f,
        )
    }
}

/** A game-start animation waiting to play. [then] runs when it ends. */
object LaunchFx {
    class Request(val app: AppEntry?, val title: String, val then: () -> Unit)

    var request by mutableStateOf<Request?>(null)
}

private fun DrawScope.launchScene(style: Int, level: Int, t: Float, accent: Color, effect: Color) {
    val middle = center
    val unit = size.minDimension
    glow(middle, unit * (0.3f + t), accent, 0.45f)
    if (level == 1) {
        drawCircle(accent.copy(alpha = 1f - t), unit * (0.18f + 0.15f * t), middle, style = Stroke(6f))
        return
    }
    val many = listOf(0, 0, 1, 2, 4)[level]
    when (style) {
        1 -> for (i in 0 until 7 * many) {
            // Rings flying toward the viewer, twisting as they come.
            val near = (i / (7f * many) + t * 1.6f) % 1f
            val radius = unit * 0.06f / (1.05f - near)
            val drift = Offset(cos(near * 6f) * unit * 0.04f, sin(near * 6f) * unit * 0.04f) * (1f - near)
            if (level >= 3) drawCircle(Color.Black.copy(alpha = 0.5f * near), radius, middle + drift + Offset(10f, 14f), style = Stroke(4f + 22f * near))
            drawCircle((if (i % 2 == 0) accent else effect).copy(alpha = near), radius, middle + drift, style = Stroke(2f + 16f * near))
        }
        2 -> for (i in 0 until 90 * many) {
            val travel = (noise(i, 1) + t * (1f + noise(i, 2))) % 1f
            val angle = noise(i, 3) * 2f * PI.toFloat()
            val direction = Offset(cos(angle), sin(angle))
            val far = travel * travel * size.maxDimension
            drawLine(
                (if (i % 3 == 0) effect else Color.White).copy(alpha = travel),
                middle + direction * far, middle + direction * (far + travel * unit * 0.25f * t), 1f + 4f * travel,
            )
        }
        3 -> {
            for (i in 0 until 4 * many) {
                val angle = i * 2f * PI.toFloat() / (4 * many) + t * 4f
                val orbit = unit * (0.42f - 0.1f * t)
                val p = middle + Offset(cos(angle) * orbit, sin(angle) * orbit * 0.45f)
                cube(p, unit * 0.035f * (1.3f + sin(angle) * 0.5f), t * 8f + i, t * 6f, effect, shadowed = level >= 3)
            }
        }
        else -> {
            for (i in 0 until 40 * many) {
                val angle = noise(i, 1) * 2f * PI.toFloat()
                val far = t * unit * (0.2f + 0.8f * noise(i, 2))
                drawCircle(effect.copy(alpha = 1f - t), 3f + 8f * noise(i, 3), middle + Offset(cos(angle), sin(angle)) * far)
            }
            if (level >= 3) shadow(middle + Offset(0f, unit * 0.28f), unit * 0.3f, 0.7f)
        }
    }
    if (level == 4) {
        for (i in 0 until 3) {
            val ring = (t * 1.5f + i / 3f) % 1f
            drawCircle(effect.copy(alpha = (1f - ring) * 0.7f), unit * ring, middle, style = Stroke(3f))
        }
    }
}

@Composable
fun LaunchOverlay(store: Store) {
    val request = LaunchFx.request ?: return
    val level = motionLevel(store)
    val style = store.launchStyle
    fun finish() {
        if (LaunchFx.request === request) {
            LaunchFx.request = null
            request.then()
        }
    }
    if (level == 0 || style == 0) {
        LaunchedEffect(request) { finish() }
        return
    }
    var t by remember(request) { mutableStateOf(0f) }
    val length = 1700f * speedFactor(store)
    LaunchedEffect(request) {
        val start = withFrameMillis { it }
        while (t < 1f) {
            t = withFrameMillis { ((it - start) / length).coerceAtMost(1f) }
        }
        finish()
    }
    BackHandler { LaunchFx.request = null }
    val accent = store.accentColor
    val effect = store.effectColor
    val context = LocalContext.current
    val face = remember(request) {
        val drawable = request.app?.icon ?: context.packageManager.getApplicationIcon(context.packageName)
        val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val old = drawable.copyBounds()
        drawable.setBounds(0, 0, 256, 256)
        drawable.draw(android.graphics.Canvas(bitmap))
        drawable.bounds = old
        bitmap
    }
    val shake = if (level == 4 && t > 0.6f) sin(t * 140f) * 10f * (t - 0.6f) else 0f
    Box(
        Modifier.fillMaxSize().background(Color(0xFF05060A))
            // Tap to skip the animation.
            .clickable(remember { MutableInteractionSource() }, null) { finish() }
            .graphicsLayer { translationX = shake * density },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            launchScene(style, level, t, accent, effect)
            if (style == 3) {
                // Spin in, settle facing the player, then rush forward into the game.
                val settle = (t / 0.72f).coerceAtMost(1f)
                val left = (1f - settle) * (1f - settle) * (1f - settle)
                val rush = ((t - 0.72f) / 0.28f).coerceIn(0f, 1f)
                val half = size.minDimension * (0.1f + 0.1f * settle + 1.1f * rush * rush)
                iconCube(face, center, half, left * 2.4f, left * 7.8f, accent, 1f - rush * rush)
            }
        }
        val icon = Modifier.size(112.dp).graphicsLayer {
            val rise = (t * 2.5f).coerceAtMost(1f)
            alpha = rise
            val grow = if (level == 1) 0.9f + 0.1f * rise else 0.4f + 0.6f * rise + 0.5f * t * t
            scaleX = grow
            scaleY = grow
            if (style == 4 && level >= 2) {
                rotationY = (1f - t) * (1f - t) * 720f
                cameraDistance = 10f * density
            }
        }
        if (style != 3) {
            if (request.app != null) AppIcon(request.app, icon) else Icon(Icons.Default.PlayArrow, null, icon)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(request.title.uppercase(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(12.dp))
            Canvas(Modifier.width(220.dp).height(4.dp)) {
                drawRect(Color.White.copy(alpha = 0.15f))
                drawRect(accent, size = Size(size.width * t, size.height))
            }
        }
    }
}
