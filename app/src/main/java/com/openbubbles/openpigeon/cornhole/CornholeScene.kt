package com.openbubbles.openpigeon.cornhole

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** Projects the board onto the screen and draws it, the lawn and the bags. */
internal class CornholeScene {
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

    /** Matches CornholeRules.BAG_COLORS. The first entry is replaced by the player's own color. */
    private val bagPalette = intArrayOf(
        blue,
        blue,
        red,
        0xFFA8E449.toInt(),
        0xFFFFBF36.toInt(),
        0xFFAE85FF.toInt(),
        0xFF38E3C4.toInt(),
    )

    /** Each player's chosen bag color, indexed by player number. */
    val bagColors = IntArray(3)
    var boardStyle = 0
    var version = CornholeRules.CURRENT_VERSION

    private val isClassic: Boolean
        get() = version == 1
    private val holeZ: Float
        get() = CornholeRules.holeZ(isClassic)

    // The slope makes the board look shorter than it is, so circles on it are squashed to match.
    private val boardAspect = 2.64f * 2f * sqrt(1f - (8.5f / 48f).pow(2)) / 3.15f
    private val diskAspect: Float
        get() = if (version == 3) boardAspect else 1.011f

    /** A rounded square, as x and y pairs. */
    private val bagOutline = FloatArray(64) {
        val angle = (it / 2) * PI.toFloat() / 16
        val value = if (it % 2 == 0) cos(angle) else sin(angle)
        value.sign * abs(value).pow(0.38f)
    }

    private val pitchCos = cos(CAMERA_PITCH)
    private val pitchSin = sin(CAMERA_PITCH)
    private var cameraHeight = 0f
    private var cameraBack = 0f
    private var focalLength = 1f
    private var centerY = 0f

    var centerX = 0f
        private set
    var startY = 0f
        private set
    val startRadius: Float
        get() = scaleAt(0f, HAND_HEIGHT) * 0.23f

    fun playerColor(player: Int): Int {
        val style = bagColors[player]
        if (style != 0) return bagPalette[style]

        // Swaps to the other default color if the opponent picked this one.
        return bagPalette[if (bagColors[3 - player] == player) 3 - player else player]
    }

    private fun starColor(player: Int): Int {
        return if (player == 2 && bagColors[1] != 0 && bagColors[1] == bagColors[2]) ink else white
    }

    private fun depthAt(z: Float, height: Float): Float {
        return (z + cameraBack) * pitchCos + (cameraHeight - height) * pitchSin
    }

    private fun ratioAt(z: Float, height: Float): Float {
        return ((cameraHeight - height) * pitchCos - (z + cameraBack) * pitchSin) / depthAt(z, height)
    }

    /** Pixels per unit at a point on the board. */
    private fun scaleAt(z: Float, height: Float): Float {
        return focalLength / depthAt(z, height)
    }

    private fun screenX(x: Float, z: Float, height: Float): Float {
        return centerX + x * scaleAt(z, height)
    }

    private fun screenY(z: Float, height: Float): Float {
        return centerY + focalLength * ratioAt(z, height)
    }

    private fun surfaceHeight(z: Float): Float {
        return 0.16f + 0.15f * (z - 5.4f)
    }

    fun resize(width: Float, height: Float) {
        val isLandscape = width > height
        centerX = width / 2
        cameraHeight = if (isLandscape) 6.6f else 10.6f
        cameraBack = if (isLandscape) 12f else 8f

        val top = if (isLandscape) height * 0.18f else height * 0.19f
        val bottom = height * (if (isLandscape) 0.795f else 0.83f)
        val near = ratioAt(0f, HAND_HEIGHT)
        val far = ratioAt(8.55f, 0.64f)
        focalLength = min((bottom - top) / (near - far), width * depthAt(0f, 0f) / 2.4f)
        centerY = (top + bottom - focalLength * (near + far)) / 2
        startY = screenY(0f, HAND_HEIGHT)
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

    /** Traces a circle lying on the board into path. */
    private fun traceDisk(x: Float, z: Float, radius: Float, height: Float) {
        path.rewind()
        for (i in 0..48) {
            val angle = i * PI.toFloat() / 24
            val pointZ = z + radius * sin(angle) / diskAspect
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
        canvas.drawColor((if (darkMode) 0xFF103533 else 0xFF225845).toInt())
        drawLawn(canvas, darkMode)

        setFill(ink)
        paint.shader = LinearGradient(
            0f, 0f, 0f, height,
            intArrayOf(0xC0091727.toInt(), 0x00091727, 0x00091727, 0xBC091727.toInt()),
            floatArrayOf(0f, 0.19f, 0.8f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width, height, paint)
    }

    fun drawBagPreview(canvas: Canvas, width: Float, height: Float, style: Int) {
        aimPreviewCamera(width)
        bagColors[1] = style
        focalLength = width * depthAt(0f, HAND_HEIGHT)
        centerY = height / 2 - focalLength * ratioAt(0f, HAND_HEIGHT)

        if (style == 0) {
            drawBag(canvas, -0.15f, 0f, HAND_HEIGHT, 2, -12f, 0.95f)
            drawBag(canvas, 0.15f, 0f, HAND_HEIGHT, 1, 12f, 0.95f)
        } else {
            drawBag(canvas, 0f, 0f, HAND_HEIGHT, 1, 12f, 1.27f)
        }
    }

    fun drawBoardPreview(canvas: Canvas, width: Float, height: Float, style: Int) {
        aimPreviewCamera(width)
        boardStyle = style
        focalLength = width * 0.35f * depthAt(5.4f, 0.16f)
        centerY = height / 2 - focalLength * (ratioAt(5.4f, 0.16f) + ratioAt(8.55f, 0.63f)) / 2
        drawBoard(canvas)
    }

    private fun aimPreviewCamera(width: Float) {
        centerX = width / 2
        cameraHeight = 10.6f
        cameraBack = 8f
    }

    /** Draws a bag's points popping up from where it landed. time runs from 0 to 1. */
    fun drawPoints(canvas: Canvas, x: Float, z: Float, player: Int, points: Int, time: Float) {
        if (time <= 0f || time >= 1f) return

        val surface = surfaceHeight(z)
        val radius = scaleAt(z, surface) * 0.26f * (1f - (1f - time).pow(4))
        val chipY = screenY(z, surface) - radius * (1.4f + time * 1.85f)
        drawChip(canvas, screenX(x, z, surface), chipY, radius, player, "+$points")
    }

    fun drawChip(canvas: Canvas, x: Float, y: Float, radius: Float, player: Int, text: String) {
        if (radius <= 0f) return

        setFill(ink)
        canvas.drawCircle(x, y, radius, paint)
        drawRing(canvas, x, y, radius, playerColor(player), radius * 0.12f)
        drawLabel(canvas, text, x, y, radius * if (text.length > 2) 0.8f else 1.05f, white)
    }

    private fun drawLawn(canvas: Canvas, dark: Boolean) {
        for (row in 0..11) {
            val z = 12f - row * 1.25f
            for (column in -6..5) {
                val x = column * 1.25f
                val color = if ((row + column) % 2 == 0) 0xFF388960 else 0xFF419266
                val shade = if ((row + column) % 2 == 0) 0xFF1C5A48 else 0xFF246651
                drawStrip(canvas, if (dark) shade.toInt() else color.toInt(), x, x + 1.26f, z - 1.27f, z, 0f, 0f)
            }
        }
        for (side in listOf(-1f, 1f)) {
            val x = side * 1.88f
            drawStrip(canvas, 0x68F6F8BC, x, x + 0.024f, -1f, 11f, 0f, 0f)
            for (i in 0..7) {
                drawStrip(canvas, 0x4DF9FBE1, x, x - side * 0.13f, i + 0.5f, i + 0.535f, 0f, 0f)
            }
        }
        drawStrip(canvas, 0x61FFF5DB, -1.88f, 1.9f, 0.84f, 0.88f, 0f, 0f)
        drawStrip(canvas, 0x510B3023, -1.3f, 1.59f, 5.14f, 8.8f, 0f, 0f)
        drawBoard(canvas)
    }

    private fun drawBoard(canvas: Canvas) {
        drawStrip(canvas, 0xFF753F2B.toInt(), -1.32f, 1.32f, 5.4f, 5.4f, 0f, 0.16f)
        for (i in 0..7) {
            val x = -1.32f + i * 0.33f
            val wood = if (boardStyle == 3) (if (i % 2 == 0) 0xFF64372A else 0xFF834930) else (if (i % 2 == 0) 0xFFF5BF77 else 0xFFFFCE87)
            drawStrip(canvas, wood.toInt(), x, x + 0.332f, 5.4f, 8.55f, surfaceHeight(5.4f), surfaceHeight(8.55f))
        }
        for (side in listOf(-1f, 1f)) {
            val x = 1.32f * side
            drawStrip(canvas, white, x, x - side * 0.046f, 5.4f, 8.55f, surfaceHeight(5.4f), surfaceHeight(8.55f))
            if (boardStyle == 1) {
                for (i in 0..5) {
                    val a = side * 1.28f * i / 6
                    val b = side * 1.28f * (i + 1) / 6
                    drawPolygon(canvas, if (i % 2 == 0) 0xFFFF7042.toInt() else 0xFFE34256.toInt(), 0f, 7.82f, surfaceHeight(7.82f), a, 5.4f, surfaceHeight(5.4f), b, 5.4f, surfaceHeight(5.4f))
                }
            } else if (boardStyle == 2) {
                for (i in 0..1) {
                    val a = side * (if (i == 0) 0.47f else 0.85f)
                    drawStrip(canvas, if (i == 0) 0xFF154557.toInt() else 0xFF109A99.toInt(), a, a + side * (if (i == 0) 0.31f else 0.09f), 5.4f, 8.55f, 0.16f, surfaceHeight(8.55f))
                }
            } else if (boardStyle == 3) {
                drawStrip(canvas, gold, 1.12f * side, 1.15f * side, 5.4f, 8.55f, 0.16f, surfaceHeight(8.55f))
                for (z in listOf(5.7f, 8.25f)) drawStrip(canvas, gold, 0f, side * 1.14f, z, z + 0.04f, surfaceHeight(z), surfaceHeight(z + 0.04f))
            } else {
                for (i in 0..2) {
                    val z = 5.52f + i * 0.41f
                    val far = z + 1.21f
                    drawPolygon(canvas, listOf(0xFF174669.toInt(), white, 0xFFDA5046.toInt())[i], 0f, z, surfaceHeight(z), side * 1.27f, far, surfaceHeight(far), side * 1.27f, far + 0.41f, surfaceHeight(far + 0.41f), 0f, z + 0.41f, surfaceHeight(z + 0.41f))
                }
            }
            for (z in listOf(5.56f, 8.39f)) drawDisk(canvas, side * 1.17f, z, 0.036f, 0f, 0xFF8A5036.toInt())
        }
        drawDisk(canvas, 0f, holeZ, 0.504f, 0f, 0xFF153348.toInt())
        drawDisk(canvas, 0f, holeZ, 0.427f, 0f, white)
        drawDisk(canvas, 0f, holeZ, if (version == 3) 0.33f else 0.351f, 0f, 0xFF683F28.toInt())
        drawDisk(canvas, 0f, holeZ - 0.035f, if (version == 3) 0.277f else 0.309f, 0f, 0xFF192332.toInt())
    }

    fun drawBag(
        canvas: Canvas,
        x: Float,
        z: Float,
        height: Float,
        player: Int,
        angle: Float,
        scale: Float = 1f,
        code: Int = 1,
    ) {
        if (scale <= 0f) return

        if (version == 3) {
            drawClothBag(canvas, x, z, height, player, angle, scale, code)
        } else {
            drawFlatBag(canvas, x, z, height, player, angle, scale)
        }
    }

    /** A cloth bag that bends over the hole and the edges of the board. */
    private fun drawClothBag(
        canvas: Canvas,
        x: Float,
        z: Float,
        height: Float,
        player: Int,
        angle: Float,
        scale: Float,
        code: Int,
    ) {
        val a = angle * PI.toFloat() / 180f
        val angleCos = cos(a)
        val angleSin = sin(a)
        val ground = if (z in 5.4f..8.55f && abs(x) <= 1.32f) surfaceHeight(z) else 0f
        val falling = abs(code) == 2
        val contact = if (falling) 1f else (1f - max(0f, height - ground - 0.065f) * 5f).coerceIn(0f, 1f)
        val size = scale * (0.215f + 0.115f * (z / 5.4f).coerceIn(0f, 1f))
        val base = if (code == 2) height - 0.065f else max(ground, height - 0.065f)
        val thick = 0.105f + 0.052f * (1f - contact)
        val fabric = playerColor(player)
        val shade = 0xFF000000.toInt() or ((fabric and 0xFEFEFE) ushr 1)
        val s = scaleAt(z, ground) * size
        val behind = (z > 8.55f && height < surfaceHeight(8.55f) + 0.065f) || (z in 5.4f..8.55f && abs(x) > 1.32f && height + 0.04f < surfaceHeight(z))
        if (behind || code == 2) {
            canvas.save()
            if (behind) {
                path.rewind()
                path.moveTo(screenX(-1.32f, 5.4f, 0.16f), screenY(5.4f, 0.16f))
                path.lineTo(screenX(1.32f, 5.4f, 0.16f), screenY(5.4f, 0.16f))
                path.lineTo(screenX(1.32f, 8.55f, surfaceHeight(8.55f)), screenY(8.55f, surfaceHeight(8.55f)))
                path.lineTo(screenX(-1.32f, 8.55f, surfaceHeight(8.55f)), screenY(8.55f, surfaceHeight(8.55f)))
                path.close()
                canvas.clipOutPath(path)
            } else {
                traceDisk(0f, holeZ, 0.33f, 0f)
                canvas.clipPath(path)
            }
        }
        setFill(0x490B1020)
        canvas.drawOval(screenX(x, z, ground) - s, screenY(z, ground) - 0.48f * s, screenX(x, z, ground) + s, screenY(z, ground) + 0.48f * s, paint)
        fun stitch(i: Int, u: Float, v: Float, lift: Float) {
            val px = x + size * (u * angleCos + v * angleSin)
            val pz = z + size * (v * angleCos - u * angleSin) * (1f - (1f - 1f / boardAspect) * contact)
            val edge = max(abs(px) - 1.32f, max(5.4f - pz, pz - 8.55f) * boardAspect)
            val socket = 0.33f - hypot(px, (pz - holeZ) * boardAspect)
            val droop = if (ground == 0f || code == 2) 0f else max(edge, socket).coerceIn(0f, 0.22f) * 0.47f
            val py = base + contact * ((pz - z) * 0.15f - droop) + lift * scale
            if (i == 0) path.moveTo(screenX(px, pz, py), screenY(pz, py)) else path.lineTo(screenX(px, pz, py), screenY(pz, py))
        }
        fun cloth(width: Float, lift: Float, color: Int, seam: Boolean = false) {
            setFill(color)
            path.rewind()
            for (i in 0 until 32) {
                val u = bagOutline[2 * i] * width
                val v = bagOutline[2 * i + 1] * width
                stitch(i, u, v, lift)
            }
            path.close()
            if (seam) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = max(0.6f, s * 0.048f)
            }
            canvas.drawPath(path, paint)
        }
        cloth(1f, 0f, shade)
        cloth(1f, thick * 0.42f, shade)
        cloth(0.98f, thick, fabric)
        cloth(0.84f, thick + 0.006f, 0x9AFFFFFF.toInt(), true)
        setFill(starColor(player))
        path.rewind()
        for (i in 0..9) {
            val r = if (i % 2 == 0) 0.54f else 0.23f
            stitch(i, r * sin(i * PI.toFloat() / 5), r * cos(i * PI.toFloat() / 5), thick + 0.013f)
        }
        path.close()
        canvas.drawPath(path, paint)
        if (behind || code == 2) canvas.restore()
    }

    /** The simpler bag from versions 1 and 2. */
    private fun drawFlatBag(
        canvas: Canvas,
        x: Float,
        z: Float,
        height: Float,
        player: Int,
        angle: Float,
        scale: Float,
    ) {
        val pixels = scaleAt(z, height)
        val bagX = screenX(x, z, height)
        val bagY = screenY(z, height)
        val surface = if (z in 5.4f..8.55f && abs(x) < 1.32f) surfaceHeight(z) else 0f

        canvas.save()
        setFill(0x590C1020)
        val shadow = pixels * 0.226f * scale
        val shadowY = screenY(z, surface)
        canvas.drawOval(bagX - shadow, shadowY - shadow * 0.42f, bagX + shadow, shadowY + shadow * 0.42f, paint)

        val size = if (isClassic || z < 0.01f) 0.21f else 0.21f + min(1f, z / 5.4f) * 0.11f
        val r = pixels * size * scale
        val fabric = playerColor(player)
        val shade = 0xFF000000.toInt() or ((fabric and 0xFEFEFE) ushr 1)

        canvas.translate(bagX, bagY)
        canvas.scale(1f, if (height - surface > 0.1f) 0.85f else 0.68f)
        canvas.rotate(angle)
        setFill(shade)
        canvas.drawRoundRect(-r, -r, r, r, r * 0.29f, r * 0.29f, paint)
        setFill(fabric)
        canvas.drawRoundRect(-r, -r, r, 0.81f * r, r * 0.29f, r * 0.29f, paint)

        setFill(0x88FFFFFF.toInt())
        paint.strokeWidth = r * 0.057f
        paint.style = Paint.Style.STROKE
        canvas.drawRoundRect(-0.81f * r, -0.84f * r, 0.81f * r, 0.65f * r, r * 0.21f, r * 0.21f, paint)
        drawLabel(canvas, "★", 0f, -0.07f * r, r * 1.09f, starColor(player))
        canvas.restore()
    }

    companion object {
        /** How high the next bag is held before it's thrown. */
        const val HAND_HEIGHT = 0.78f

        private const val CAMERA_PITCH = 0.707f
    }
}
