package com.openbubbles.openpigeon.skeeball

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Projects the machine onto the screen and draws it and the ball. */
internal class SkeeballScene {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val path = Path()

    val blue = 0xFF4BB4FF.toInt()
    val red = 0xFFFF655C.toInt()
    val gold = 0xFFFFD984.toInt()
    val white = 0xFFFFFAEB.toInt()
    val ink = 0xFF10132D.toInt()

    var version = SkeeballRules.CURRENT_VERSION
    private val isClassic: Boolean
        get() = version == 1
    private val rings: FloatArray
        get() = SkeeballRules.rings(version)

    // Saved while drawing the machine so the ball can pass behind each ring's front edge.
    private val lips = Array(RING_COUNT) { Path() }
    private val backs = Array(RING_COUNT) { Path() }
    private val lipY = FloatArray(RING_COUNT)

    private val pitchCos = cos(CAMERA_PITCH)
    private val pitchSin = sin(CAMERA_PITCH)
    private var cameraBack = 0f
    private var cameraHeight = 0f
    private var focalLength = 1f
    private var centerY = 0f

    var centerX = 0f
        private set
    var startY = 0f
        private set
    val startRadius: Float
        get() = scaleAt(0f, BALL_RADIUS) * BALL_RADIUS

    fun playerColor(player: Int): Int {
        return if (player == 1) blue else red
    }

    private fun depthAt(z: Float, height: Float): Float {
        return (z + cameraBack) * pitchCos + (cameraHeight - height) * pitchSin
    }

    private fun ratioAt(z: Float, height: Float): Float {
        return ((cameraHeight - height) * pitchCos - (z + cameraBack) * pitchSin) / depthAt(z, height)
    }

    /** Pixels per unit at a point on the machine. */
    private fun scaleAt(z: Float, height: Float): Float {
        return focalLength / depthAt(z, height)
    }

    private fun screenX(x: Float, z: Float, height: Float): Float {
        return centerX + x * scaleAt(z, height)
    }

    private fun screenY(z: Float, height: Float): Float {
        return centerY + focalLength * ratioAt(z, height)
    }

    /** The wooden ramp, which curves up at the end. */
    private fun rampHeight(z: Float): Float {
        return max(0f, z - 3.3f).pow(2) * 0.5f
    }

    private fun surfaceHeight(z: Float): Float {
        return if (z >= 4.5f) 0.12f + 0.86f * (z - 4.5f) else rampHeight(z)
    }

    private fun railHeight(z: Float): Float {
        if (z <= 4.5f) return rampHeight(z)
        return surfaceHeight(z) + 0.6f * max(0f, 1f - (z - 4.5f) / 1.2f)
    }

    fun resize(width: Float, height: Float) {
        val isLandscape = width > height
        centerX = width / 2
        cameraHeight = 5.9f
        cameraBack = if (isLandscape) 12f else 8.8f

        val top = if (isLandscape) height * 0.18f else height * 0.19f
        val bottom = height * (if (isLandscape) 0.795f else 0.83f)
        val near = ratioAt(0f, BALL_RADIUS)
        val far = ratioAt(8.85f, 4.05f)
        focalLength = min((bottom - top) / (near - far), width * depthAt(0f, 0f) / 3.62f)
        centerY = (top + bottom - focalLength * (near + far)) / 2
        startY = screenY(0f, BALL_RADIUS)
    }

    private fun setFill(color: Int) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = color
    }

    fun drawLabel(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int) {
        setFill(color)
        paint.textSize = size
        canvas.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    fun drawRing(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int, width: Float) {
        setFill(color)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        canvas.drawCircle(x, y, radius, paint)
    }

    /** Fills a shape. Each point is x, z and height. */
    private fun drawPolygon(canvas: Canvas, color: Int, vararg points: Float) {
        setFill(color)
        path.rewind()
        for (i in points.indices step 3) {
            val x = screenX(points[i], points[i + 1], points[i + 2])
            val y = screenY(points[i + 1], points[i + 2])
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawStrip(
        canvas: Canvas,
        color: Int,
        left: Float,
        right: Float,
        near: Float,
        far: Float,
        nearHeight: Float,
        farHeight: Float,
    ) {
        drawPolygon(
            canvas,
            color,
            left, near, nearHeight,
            right, near, nearHeight,
            right, far, farHeight,
            left, far, farHeight,
        )
    }

    /** Traces a circle lying on the machine into path. */
    private fun traceDisk(x: Float, z: Float, radius: Float, height: Float) {
        path.rewind()
        for (i in 0..48) {
            val angle = i * PI.toFloat() / 24
            val pointZ = z + radius * sin(angle) / RING_ASPECT
            val pointHeight = surfaceHeight(pointZ) + height
            val pointX = screenX(x + cos(angle) * radius, pointZ, pointHeight)
            if (i == 0) {
                path.moveTo(pointX, screenY(pointZ, pointHeight))
            } else {
                path.lineTo(pointX, screenY(pointZ, pointHeight))
            }
        }
        path.close()
    }

    private fun drawDisk(canvas: Canvas, x: Float, z: Float, radius: Float, height: Float, color: Int) {
        traceDisk(x, z, radius, height)
        setFill(color)
        canvas.drawPath(path, paint)
    }

    fun drawBackground(canvas: Canvas, width: Float, height: Float, darkMode: Boolean) {
        canvas.drawColor((if (darkMode) 0xFF090D21 else 0xFF151637).toInt())
        if (version >= 3) {
            drawCabinet(canvas)
        } else {
            drawClassicLane(canvas)
        }

        setFill(ink)
        paint.shader = LinearGradient(
            0f, 0f, 0f, height,
            intArrayOf(0xC0091727.toInt(), 0x00091727, 0x00091727, 0xBC091727.toInt()),
            floatArrayOf(0f, 0.19f, 0.8f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width, height, paint)
    }

    private fun drawCabinet(canvas: Canvas) {
        drawPanel(canvas, -1.62f, 1.62f, 4.5f, 9.08f, NAVY)
        drawPanel(canvas, -1.51f, 1.51f, 4.5f, 8.91f, PLUM)
        drawPanel(canvas, -1.48f, 1.48f, 4.5f, 8.82f, CHERRY)
        drawPanel(canvas, -1.75f, 1.75f, 8.90f, 9.24f, ENAMEL)
        drawPanel(canvas, -1.76f, 1.76f, 9.23f, 9.31f, BRASS)
        drawPanel(canvas, -1.51f, 1.51f, 8.87f, 8.93f, CREAM)

        drawRings(canvas)
        drawRamp(canvas)
        drawRails(canvas)
    }

    private fun drawPanel(canvas: Canvas, left: Float, right: Float, near: Float, far: Float, color: Int) {
        drawStrip(canvas, color, left, right, near, far, surfaceHeight(near), surfaceHeight(far))
    }

    private fun drawRings(canvas: Canvas) {
        if (version >= 4) {
            for (i in 0..8 step 4) drawCup(canvas, i)
        }

        drawDisk(canvas, 0f, rings[21], rings[22], 0f, 0xFF862441.toInt())
        drawRingWall(canvas, 20, false)
        drawRingWall(canvas, 24, true)
        val firstFrontCup = if (version >= 4) 12 else 0
        for (i in firstFrontCup..16 step 4) drawCup(canvas, i)
        for (i in listOf(20, 24)) {
            val z = rings[i + 1] - rings[i + 2] / 1.319f + (if (i == 20) 0.215f else 0.244f)
            val h = surfaceHeight(z) + 0.06f
            drawLabel(canvas, rings[i + 3].toInt().toString(), centerX, screenY(z, h), scaleAt(z, h) * 0.245f, white)
        }
    }

    /** Saves the area above a ring's front edge, which is where a ball inside it can be seen. */
    private fun traceLip(i: Int, radius: Float, height: Float) {
        val x = rings[i]
        val z = rings[i + 1]
        val edge = lips[i / 4]
        edge.rewind()
        val top = screenY(z, surfaceHeight(z) + height)
        edge.moveTo(2 * centerX, top)
        for (j in 0..48) {
            val a = j * PI.toFloat() / 48
            val d = z - radius * sin(a) / 1.319f
            val h = surfaceHeight(d) + height
            edge.lineTo(screenX(x + radius * cos(a), d, h), screenY(d, h))
            if (j == 24) lipY[i / 4] = screenY(d, h)
        }
        edge.lineTo(0f, top)
        edge.lineTo(0f, 0f)
        edge.lineTo(2 * centerX, 0f)
        edge.close()
    }

    private fun drawRingWall(canvas: Canvas, i: Int, outer: Boolean) {
        val x = rings[i]
        val z = rings[i + 1]
        val r = rings[i + 2]
        val n = if (outer) 48 else 96
        fun band(a: Float, h: Float, b: Float, k: Float, color: Int, outline: Path? = null) {
            setFill(color)
            path.rewind()
            for (j in 0..2 * n + 1) {
                val front = j <= n
                val radius = if (front) a else b
                val angle = (if (front) j else 2 * n + 1 - j) * PI.toFloat() / 48
                val d = z - radius * sin(angle) / 1.319f
                val level = surfaceHeight(d) + (if (front) h else k)
                val u = screenX(x + radius * cos(angle), d, level)
                if (j == 0) path.moveTo(u, screenY(d, level)) else path.lineTo(u, screenY(d, level))
                if (j == n) outline?.set(path)
            }
            path.close()
            canvas.drawPath(path, paint)
        }
        band(r + 0.075f, -0.03f, r + 0.075f, 0.16f, PLUM)
        band(r + 0.065f, 0f, r + 0.065f, 0.16f, RUBY)
        band(r, 0f, r, 0.16f, 0xFF82233A.toInt())
        traceLip(i, r - 0.02f, 0.16f)
        band(r + 0.08f, 0.16f, r - 0.02f, 0.16f, CREAM, if (outer) null else backs[i / 4])
        band(r + 0.06f, 0.16f, r - 0.01f, 0.16f, BRASS)
    }

    private fun drawCup(canvas: Canvas, i: Int) {
        val x = rings[i]
        val z = rings[i + 1]
        val r = rings[i + 2]
        drawDisk(canvas, x, z - 0.04f, r + 0.12f, 0f, PLUM)
        drawDisk(canvas, x, z, r + 0.082f, 0.04f, RUBY)
        drawDisk(canvas, x, z, r + 0.067f, 0.105f, if (i < 8) BRASS else CREAM)
        backs[i / 4].set(path)
        traceLip(i, r + 0.01f, 0.11f)
        drawDisk(canvas, x, z, r + 0.01f, 0.11f, PLUM)
        drawDisk(canvas, x, z - 0.024f, r - 0.025f, 0.105f, 0xFF21172B.toInt())
        val h = surfaceHeight(z) + 0.096f
        drawLabel(canvas, rings[i + 3].toInt().toString(), screenX(x, z, h), screenY(z, h), scaleAt(z, h) * (if (i < 8) 0.192f else 0.244f), if (i < 8) gold else white)
    }

    private fun drawRamp(canvas: Canvas) {
        val bevel = 0xFFBA6124.toInt()
        val honey = 0xFFEF9938.toInt()
        val oak = 0xFFF9AA45.toInt()
        for (j in 15 downTo 0) {
            val a = if (j == 0) -2.8f else 3.3f + (j - 1) * 0.08f
            val b = if (j == 0) 3.3f else 3.3f + j * 0.08f
            drawStrip(canvas, bevel, -1.51f, 1.51f, a, b + 0.01f, rampHeight(a), rampHeight(b))
            for (i in 0..9) {
                val x = -1.5f + i * 0.3f
                drawStrip(canvas, if (i % 2 == 0) honey else oak, x, x + 0.303f, a, b + 0.006f, rampHeight(a), rampHeight(b))
            }
        }
        drawStrip(canvas, CREAM, -1.5f, 1.5f, 4.47f, 4.5f, rampHeight(4.47f), 0.73f)
        for (i in -2..2) {
            val x = i * 0.43f
            val z = 2.65f - abs(i) * 0.24f
            drawPolygon(canvas, 0x99322741.toInt(), x - 0.085f, z, 0f, x, z + 0.26f, 0f, x + 0.085f, z, 0f)
        }
    }

    private fun drawRails(canvas: Canvas) {
        val stations = listOf(-2.8f, 3.3f) + List(15) { 3.3f + (it + 1) * 0.08f } + listOf(5.7f, 9.14f)
        for (side in listOf(-1f, 1f)) {
            for (j in stations.lastIndex downTo 1) {
                val a = stations[j - 1]
                val b = stations[j]
                val y = railHeight(a)
                val top = railHeight(b)
                fun trim(l: Float, r: Float, base: Float, up: Float, color: Int) {
                    drawPolygon(canvas, color, l * side, a, y + base, r * side, a, y + up, r * side, b, top + up, l * side, b, top + base)
                }
                trim(1.5f, 1.5f, -0.018f, 0.20f, NAVY)
                trim(1.5f, 1.78f, 0.20f, 0.20f, ENAMEL)
                trim(1.78f, 1.78f, 0.20f, -0.08f, NAVY)
                trim(1.5f, 1.56f, 0.204f, 0.204f, CREAM)
                trim(1.56f, 1.59f, 0.204f, 0.204f, BRASS)
                trim(1.71f, 1.78f, 0.204f, 0.204f, BRASS)
            }
            for (j in 0..10) {
                val z = 4.7f + j * 0.414f
                val h = railHeight(z) + 0.207f
                setFill(CREAM)
                canvas.drawCircle(screenX(side * 1.65f, z, h), screenY(z, h), 0.033f * scaleAt(z, h), paint)
            }
        }
    }

    /** The machine from versions 1 and 2, with separate targets instead of rings. */
    private fun drawClassicLane(canvas: Canvas) {
        val pink = 0xFFFF60AD.toInt()
        val cyan = 0xFF69FCF9.toInt()
        drawStrip(canvas, 0xFF080D24.toInt(), -2.01f, 2.01f, 4.42f, 9.14f, surfaceHeight(4.5f) - 0.1f, surfaceHeight(9.14f))
        drawStrip(canvas, 0xFF624793.toInt(), -1.94f, 1.94f, 4.46f, 9.08f, surfaceHeight(4.5f), surfaceHeight(9.08f))
        drawStrip(canvas, 0xFF251E44.toInt(), -1.87f, 1.87f, 4.5f, 8.99f, surfaceHeight(4.5f), surfaceHeight(8.99f))
        drawStrip(canvas, 0xFF39285A.toInt(), -1.52f, 1.52f, 4.5f, 8.88f, surfaceHeight(4.5f), surfaceHeight(8.88f))
        drawStrip(canvas, pink, -1.89f, 1.89f, 8.95f, 9.005f, surfaceHeight(8.95f), surfaceHeight(9.005f))
        for (side in listOf(-1f, 1f)) {
            val x = side * 1.56f
            drawStrip(canvas, 0xFF0E102C.toInt(), x, side * 1.86f, 4.5f, 8.93f, surfaceHeight(4.5f), surfaceHeight(8.93f))
            drawStrip(canvas, cyan, x, x + side * 0.033f, 4.5f, 8.92f, surfaceHeight(4.5f), surfaceHeight(8.92f))
            for (i in 0..16) {
                val z = i * 0.25f + 4.68f
                val h = surfaceHeight(z)
                val a = screenX(side * 1.72f, z, h)
                val r = scaleAt(z, h)
                setFill(if (i % 2 == 0) 0x44FF60AD else 0x4469FCF9)
                canvas.drawCircle(a, screenY(z, h), 0.096f * r, paint)
                setFill(if (i % 2 == 0) pink else cyan)
                canvas.drawCircle(a, screenY(z, h), 0.047f * r, paint)
            }
        }

        drawClassicTargets(canvas)
        drawClassicRamp(canvas)
    }

    private fun drawClassicTargets(canvas: Canvas) {
        val pink = 0xFFFF60AD.toInt()
        val cyan = 0xFF69FCF9.toInt()
        val rings = SkeeballRules.classicRings
        for (i in rings.indices step 4) {
            val x = rings[i]
            val z = rings[i + 1]
            val r = rings[i + 2]
            val score = rings[i + 3].toInt()
            for (side in if (isClassic) emptyList() else listOf(-1f, 1f)) {
                val outer = if (score == 100) 0.51f else 0.61f + 0.09f * (8.24f - z)
                val near = x + side * 0.31f
                val far = x + side * outer
                val a = z - 0.34f
                val b = z + 0.34f
                drawPolygon(canvas, 0xFF584486.toInt(), x, a, surfaceHeight(a), near, a, surfaceHeight(a), far, b, surfaceHeight(b) + 0.09f, x, b, surfaceHeight(b))
                drawPolygon(canvas, 0xFF201638.toInt(), near, a, surfaceHeight(a), near + side * 0.09f, a, surfaceHeight(a), far + side * 0.075f, b, surfaceHeight(b) + 0.09f, far, b, surfaceHeight(b) + 0.09f)
                drawPolygon(canvas, 0xFFBCA4EC.toInt(), near, a, surfaceHeight(a) + 0.04f, near + 0.04f * side, a, surfaceHeight(a) + 0.04f, far + 0.04f * side, b, surfaceHeight(b) + 0.13f, far, b, surfaceHeight(b) + 0.13f)
            }
            val rim = if (score == 100) cyan else if (score >= 40) pink else gold
            drawDisk(canvas, x, z, r + 0.085f, 0f, 0xFF171437.toInt())
            drawDisk(canvas, x, z, r + 0.055f, 0.045f, rim)
            drawDisk(canvas, x, z, r - 0.008f, 0.046f, white)
            drawDisk(canvas, x, z, r - 0.047f, 0.048f, ink)
            drawLabel(canvas, score.toString(), screenX(x, z, surfaceHeight(z)), screenY(z, surfaceHeight(z) + 0.04f), scaleAt(z, surfaceHeight(z)) * 0.248f, rim)
        }
    }

    private fun drawClassicRamp(canvas: Canvas) {
        for (j in 15 downTo 0) {
            val a = if (j == 0) -1.5f else 3.3f + (j - 1) * 0.08f
            val b = if (j == 0) 3.3f else a + 0.08f
            val y = if (j == 15) 0.72f else surfaceHeight(b)
            val base = surfaceHeight(a)
            if (j == 15) {
                drawStrip(canvas, 0xFFFFDB92.toInt(), -1.5f, 1.5f, b, b, 0.61f, 0.74f)
            }
            for (i in 0..9) {
                val x = -1.5f + i * 0.3f
                drawStrip(canvas, if (i % 2 == 0) 0xFFBB7346.toInt() else 0xFFCB8650.toInt(), x, x + 0.303f, a, b + 0.006f, surfaceHeight(a), y)
            }
            for (side in listOf(-1f, 1f)) {
                val x = side * 1.5f
                drawStrip(canvas, 0xFF482034.toInt(), x, x + side * 0.29f, a, b + 0.01f, base + 0.025f, y + 0.025f)
                drawPolygon(canvas, 0xFF762E34.toInt(), x, a, base, x, b, y, x, b, y + 0.17f, x, a, base + 0.17f)
                drawStrip(canvas, 0xFFCA4645.toInt(), x, x + side * 0.24f, a, b + 0.01f, base + 0.17f, y + 0.17f)
                drawStrip(canvas, 0xFFFFD684.toInt(), x + side * 0.025f, x + side * 0.07f, a, b + 0.01f, base + 0.18f, y + 0.18f)
                drawStrip(canvas, 0xFFEC7056.toInt(), x + side * 0.2f, x + side * 0.24f, a, b + 0.01f, base + 0.18f, y + 0.18f)
            }
        }
        for (i in -2..2) {
            val x = i * 0.43f
            val z = 2.65f - abs(i) * 0.24f
            drawPolygon(canvas, 0x992A2042.toInt(), x - 0.085f, z, 0f, x, z + 0.26f, 0f, x + 0.085f, z, 0f)
        }
    }

    fun drawBall(
        canvas: Canvas,
        x: Float,
        z: Float,
        height: Float,
        player: Int,
        angle: Float,
        scale: Float = 1f,
        points: Int = 0,
    ) {
        if (scale <= 0f) return

        val pixels = scaleAt(z, height)
        val ballX = screenX(x, z, height)
        var ballY = screenY(z, height)
        var ballScale = scale
        val surface = surfaceHeight(z)

        canvas.save()
        if (z >= 4.5f && height < 0.85f) {
            canvas.clipRect(0f, 0f, 2 * centerX, screenY(4.5f, 0.74f))
        }

        if (version >= 3 && z >= 4.5f && height - surface <= 0.16f + BALL_RADIUS) {
            for (i in rings.indices step 4) {
                val offsetZ = z - rings[i + 1]
                val distance = hypot(x - rings[i], offsetZ * RING_ASPECT)

                if (distance <= rings[i + 2]) {
                    canvas.clipPath(lips[i / 4])
                    if (points == rings[i + 3].toInt()) {
                        // Sinks behind the lip at full size instead of shrinking away.
                        ballY += (lipY[i / 4] + pixels * BALL_RADIUS - ballY) * (1f - scale).pow(2)
                        ballScale = 1f
                    }
                    break
                }
                if (i < rings.size - 4 && offsetZ > 0f && distance < rings[i + 2] + 0.4f) {
                    canvas.clipOutPath(backs[i / 4])
                }
            }
        }

        setFill(0x590C1020)
        val shadow = pixels * 0.16f * scale
        val shadowY = screenY(z, surface)
        canvas.drawOval(ballX - shadow, shadowY - shadow * 0.42f, ballX + shadow, shadowY + shadow * 0.42f, paint)

        val r = pixels * BALL_RADIUS * ballScale
        val color = playerColor(player)
        val shade = 0xFF000000.toInt() or ((color and 0xFEFEFE) ushr 1)

        canvas.translate(ballX, ballY)
        setFill(white)
        paint.shader = RadialGradient(
            -0.33f * r,
            -0.42f * r,
            1.4f * r,
            intArrayOf(white, color, shade),
            floatArrayOf(0f, 0.44f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(0f, 0f, r, paint)

        // The dot shows the ball rolling.
        setFill(0xAAFFFFFF.toInt())
        if (cos(angle) > 0) {
            canvas.drawCircle(0.23f * r, r * 0.84f * sin(angle), 0.14f * r * cos(angle), paint)
        }
        canvas.restore()
    }

    companion object {
        const val BALL_RADIUS = 0.147f

        private const val CAMERA_PITCH = 0.34f
        private const val RING_COUNT = 7

        // The bank slopes toward the player, so circles on it are squashed to match.
        private const val RING_ASPECT = 1.319f

        private const val NAVY = 0xFF152747.toInt()
        private const val ENAMEL = 0xFF3158A1.toInt()
        private const val BRASS = 0xFFFFAC33.toInt()
        private const val CREAM = 0xFFFFE5A0.toInt()
        private const val CHERRY = 0xFFAC2F41.toInt()
        private const val RUBY = 0xFFDF4750.toInt()
        private const val PLUM = 0xFF5E1B34.toInt()
    }
}
