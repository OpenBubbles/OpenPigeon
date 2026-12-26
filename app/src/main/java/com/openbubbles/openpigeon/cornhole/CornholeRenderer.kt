package com.openbubbles.openpigeon.cornhole

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PointF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Draws the board and score, turns swipes into throws and plays them back. */
internal class CornholeRenderer(context: Context) : View(context) {
    private val scene = CornholeScene()
    private val density = resources.displayMetrics.density
    private var backgroundBitmap: Bitmap? = null

    private var velocityTracker: VelocityTracker? = null
    private var animator: ValueAnimator? = null

    private var state = CornholeState()
    private var leftPlayer = 1
    private var interactive = false

    private var currentThrow: CornholeThrow? = null
    private var pathFrame = 0f

    /** Frames since the bag stopped, negative while it's still moving. */
    private var framesAfterStop = 0f
    private var fadeOut = 0f

    private var selectedBagColor = 0
    private val countedPoints = IntArray(3)

    val currentBagColor: Int
        get() = scene.bagColors[leftPlayer]

    /** Where the round totals start before they fly up to the score. */
    val tallyAnchor = PointF()

    var onThrow: (String) -> Unit = {}
    var onImpact: (Boolean, Float) -> Unit = { _, _ -> }

    var darkMode = false
        set(value) {
            field = value
            backgroundBitmap = null
            invalidate()
        }

    fun loadBagColors(message: Map<String, String>, saved: Map<String, String>?) {
        for (player in 1..2) {
            val key = "bag$player"
            scene.bagColors[player] = CornholeRules.parseBagColor(saved?.get(key) ?: message[key])
        }
    }

    fun setBagColor(color: Int) {
        selectedBagColor = color
        if (interactive) {
            scene.bagColors[leftPlayer] = color
        }
        invalidate()
    }

    fun setBoardStyle(style: Int) {
        scene.boardStyle = style
        backgroundBitmap = null
        invalidate()
    }

    fun show(newState: CornholeState, player: Int, canPlay: Boolean) {
        stop()
        state = newState
        leftPlayer = player
        if (canPlay) {
            scene.bagColors[player] = selectedBagColor
        }
        if (scene.version != newState.version) {
            scene.version = newState.version
            backgroundBitmap = null
        }
        interactive = canPlay
        invalidate()
    }

    fun stop() {
        cancelTouch()
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
        currentThrow = null
        interactive = false
    }

    fun play(thrown: CornholeThrow, player: Int, onFinished: () -> Unit) {
        show(thrown.before, player, false)
        currentThrow = thrown
        framesAfterStop = 0f
        pathFrame = 0f
        fadeOut = 0f

        val lastFrame = thrown.path.size / thrown.stride - 1
        val holdFrames = if (thrown.endsRound) {
            114 + thrown.scoringBags.size * FRAMES_PER_COUNT
        } else {
            24
        }
        var countedBags = 0
        var hasHit = false
        var hasStopped = false

        animator = ValueAnimator.ofFloat(0f, (lastFrame + holdFrames).toFloat()).apply {
            duration = (lastFrame + holdFrames) * 1000L / 60
            interpolator = LinearInterpolator()

            addUpdateListener {
                val time = it.animatedValue as Float
                framesAfterStop = time - lastFrame
                pathFrame = min(time, lastFrame.toFloat())
                fadeOut = (framesAfterStop / 10).coerceIn(0f, 1f)

                if (countedBags < thrown.scoringBags.size && framesAfterStop >= COUNT_DELAY + countedBags * FRAMES_PER_COUNT) {
                    countedBags++
                    onImpact(false, 0.46f)
                }

                val stateOffset = (pathFrame.toInt() + 1) * thrown.stride - 1
                if (!hasHit && thrown.path[stateOffset] != 0f) {
                    hasHit = true
                    onImpact(true, 0.58f)
                }
                if (time >= lastFrame && !hasStopped) {
                    hasStopped = true
                    if (thrown.points == 3) {
                        onImpact(false, 0.7f)
                    }
                }
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onFinished()
                }
            })
            start()
        }
    }

    private fun cancelTouch() {
        velocityTracker?.recycle()
        velocityTracker = null
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cancelTouch()
        backgroundBitmap = null
        scene.resize(w.toFloat(), h.toFloat())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive || event.pointerCount != 1) {
            cancelTouch()
            return false
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val reach = max(40 * density, scene.startRadius * 2.3f)
                if (hypot(event.x - scene.centerX, event.y - scene.startY) > reach) return false

                cancelTouch()
                parent.requestDisallowInterceptTouchEvent(true)
                velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
            }

            MotionEvent.ACTION_MOVE -> velocityTracker?.addMovement(event)

            MotionEvent.ACTION_UP -> {
                val tracker = velocityTracker ?: return false
                tracker.addMovement(event)
                tracker.computeCurrentVelocity(1000)

                val span = min(width, height) * 1.75f
                val move = CornholeRules.moveFromSwipe(
                    tracker.xVelocity / span,
                    -tracker.yVelocity / span,
                    state.version,
                )
                cancelTouch()
                if (move != null) {
                    interactive = false
                    onThrow(move)
                }
            }

            MotionEvent.ACTION_CANCEL -> cancelTouch()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(getBackgroundBitmap(), 0f, 0f, null)

        val thrown = currentThrow
        if (thrown != null) {
            drawThrow(canvas, thrown)
        } else {
            drawWaitingBoard(canvas)
        }
        drawHud(canvas, thrown)
    }

    private fun getBackgroundBitmap(): Bitmap {
        backgroundBitmap?.let { return it }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        scene.drawBackground(Canvas(bitmap), width.toFloat(), height.toFloat(), darkMode)
        backgroundBitmap = bitmap
        return bitmap
    }

    /** Frames since the last bag was counted, or -1 when this throw doesn't end the round. */
    private fun framesAfterCount(thrown: CornholeThrow?): Float {
        if (thrown?.endsRound != true) return -1f
        return framesAfterStop - thrown.scoringBags.size * FRAMES_PER_COUNT
    }

    private fun drawThrow(canvas: Canvas, thrown: CornholeThrow) {
        val path = thrown.path
        val lastFrame = path.size / thrown.stride - 1
        val frame = min(lastFrame, pathFrame.toInt())
        val offset = frame * thrown.stride
        val nextOffset = if (frame == lastFrame) offset else offset + thrown.stride

        fun valueAt(index: Int): Float {
            return path[offset + index] + (path[nextOffset + index] - path[offset + index]) * (pathFrame - frame)
        }

        val clearing = ((framesAfterCount(thrown) - 34) / 15).coerceIn(0f, 1f)

        for (i in 0 until thrown.stride step 4) {
            val bag = i / 4
            val isThrownBag = i == thrown.stride - 4
            val code = path[offset + i + 3].toInt()
            if (!isThrownBag && code != 1 && abs(code) != 2) continue

            val countOrder = thrown.scoringBags.indexOf(bag)
            val scale = when {
                code == 2 -> ((valueAt(i + 2) - 0.04f) / 0.45f).coerceIn(0f, 1f)
                code == 3 && !state.isClassic -> 0f
                code != 1 -> 1f - fadeOut
                countOrder < 0 -> 1f
                else -> {
                    val counted = ((framesAfterStop - COUNT_DELAY - countOrder * FRAMES_PER_COUNT) / 13).coerceIn(0f, 1f)
                    (1f - 0.5f * counted) * (1f - clearing)
                }
            }
            val angle = if (isThrownBag && pathFrame < thrown.landingFrame) {
                BAG_ANGLE + 360f * pathFrame / thrown.landingFrame
            } else {
                BAG_ANGLE
            }

            scene.drawBag(
                canvas,
                valueAt(i),
                valueAt(i + 1),
                valueAt(i + 2),
                state.bagOwner(bag),
                angle,
                scale,
                code,
            )
        }

        drawBagPoints(canvas, thrown)
    }

    /** Pops each scoring bag's points up, one at a time, and adds them to countedPoints. */
    private fun drawBagPoints(canvas: Canvas, thrown: CornholeThrow) {
        countedPoints.fill(0)
        if (!thrown.endsRound || framesAfterStop <= 0f) return

        for ((order, bag) in thrown.scoringBags.withIndex()) {
            val time = (framesAfterStop - COUNT_DELAY - order * FRAMES_PER_COUNT) / 30
            if (time < 0f) break

            val offset = thrown.path.size - thrown.stride + bag * 4
            val points = thrown.path[offset + 3].toInt()
            val owner = state.bagOwner(bag)
            countedPoints[owner] += points
            scene.drawPoints(canvas, thrown.path[offset], thrown.path[offset + 1], owner, points, time)
        }
    }

    private fun drawWaitingBoard(canvas: Canvas) {
        if (!state.isFinished) {
            for (i in state.bags.indices step 3) {
                if (state.bags[i + 2] != 1f) continue
                val z = state.bags[i + 1]
                scene.drawBag(canvas, state.bags[i], z, 0.225f + 0.15f * (z - 5.4f), state.bagOwner(i / 3), BAG_ANGLE)
            }
        }
        if (!interactive) return

        val pulse = sin((SystemClock.uptimeMillis() % 1500) * 2 * PI / 1500).toFloat()
        val radius = max(21 * density, scene.startRadius * 1.5f)
        scene.drawRing(canvas, scene.centerX, scene.startY, radius * (1f + 0.08f * pulse), 0xDDFFFFFF.toInt(), 2 * density)
        scene.drawBag(canvas, 0f, 0f, CornholeScene.HAND_HEIGHT, state.nextPlayer, BAG_ANGLE)
        postInvalidateOnAnimation()
    }

    private fun drawHud(canvas: Canvas, thrown: CornholeThrow?) {
        val isLandscape = width > height
        val unit = min(density, min(width / 355f, height / (if (isLandscape) 360f else 590f)))
        val top = min(height * 0.084f, 53 * unit)

        for (side in 0..1) {
            val player = if (side == 0) leftPlayer else 3 - leftPlayer
            val x = scene.centerX + (side * 2 - 1) * 76 * unit
            drawScore(canvas, thrown, player, x, top, unit)
            drawBagsLeft(canvas, thrown, player, x, top, unit)
            if (thrown?.endsRound == true) {
                drawRoundTotal(canvas, thrown, player, side, x, top, unit)
            }
        }

        if (interactive) {
            val y = height - min(35 * unit, height * 0.058f)
            scene.drawLabel(canvas, "Flick up to toss", scene.centerX, y, 17 * unit, scene.white)
        }
    }

    private fun drawScore(canvas: Canvas, thrown: CornholeThrow?, player: Int, x: Float, top: Float, unit: Float) {
        val phase = framesAfterCount(thrown)
        val hasSettled = thrown != null && fadeOut == 1f && (!thrown.endsRound || phase >= SCORE_FRAME)
        val shownState = if (thrown != null && hasSettled) thrown.after else state

        val gain = roundGain(thrown, player)
        val pulse = if (gain > 0 && phase in SCORE_FRAME..SCORE_FRAME + 16) {
            sin((phase - SCORE_FRAME) * PI.toFloat() / 16)
        } else {
            0f
        }
        scene.drawLabel(canvas, shownState.score(player).toString(), x, top - 5 * unit, (22 + 5 * pulse) * unit, scene.playerColor(player))
    }

    private fun roundGain(thrown: CornholeThrow?, player: Int): Int {
        if (thrown?.endsRound != true) return 0
        return thrown.after.score(player) - state.score(player)
    }

    private fun drawBagsLeft(canvas: Canvas, thrown: CornholeThrow?, player: Int, x: Float, top: Float, unit: Float) {
        val bagsEach = CornholeRules.BAGS_PER_ROUND / 2
        val thrownCount = state.bagsThrown + if (thrown != null && fadeOut == 1f) 1 else 0
        val used = (0 until thrownCount).count { state.bagOwner(it) == player }
        drawDots(canvas, bagsEach, used, x, top + 12 * unit, scene.playerColor(player), unit)
    }

    /** The round totals cancel each other out, then whatever is left flies up to the score. */
    private fun drawRoundTotal(
        canvas: Canvas,
        thrown: CornholeThrow,
        player: Int,
        side: Int,
        x: Float,
        top: Float,
        unit: Float,
    ) {
        val phase = framesAfterCount(thrown)
        if (framesAfterStop <= 0f || phase >= SCORE_FRAME) return

        val gain = roundGain(thrown, player)
        val cancelled = (min(countedPoints[1], countedPoints[2]) * ((phase - 36) / 18).coerceIn(0f, 1f)).roundToInt()
        val text = if (phase >= 54 && gain > 0) "+$gain" else (countedPoints[player] - cancelled).toString()

        val startX = if (side == 0) tallyAnchor.x else width - tallyAnchor.x
        val startY = tallyAnchor.y + 21 * unit
        val flight = if (gain > 0) ((phase - 64) / 26).coerceIn(0f, 1f) else 0f
        val chipX = x + (startX - x) * (1f - flight).pow(3) + (1 - 2 * side) * 26 * unit * sin(flight * PI.toFloat())
        val chipY = startY + (top - 5 * unit - startY) * flight * flight

        val shrink = if (gain > 0) (SCORE_FRAME - phase) / 10 else (76 - phase) / 12
        val scale = min(framesAfterStop / 9, shrink).coerceIn(0f, 1f)
        scene.drawChip(canvas, chipX, chipY, 15 * unit * scale, player, text)
    }

    private fun drawDots(canvas: Canvas, count: Int, used: Int, x: Float, y: Float, color: Int, unit: Float) {
        for (i in 0 until count) {
            val dotX = x + (i - (count - 1) * 0.5f) * 9 * unit
            if (i < used) {
                scene.drawRing(canvas, dotX, y, 2.5f * unit, 0x69FFFFFF, unit)
            } else {
                scene.drawRing(canvas, dotX, y, 1.7f * unit, color, 3.3f * unit)
            }
        }
    }

    companion object {
        private const val BAG_ANGLE = 12f

        /** Animation timing, in frames at 60 per second. */
        private const val COUNT_DELAY = 16
        private const val FRAMES_PER_COUNT = 21
        private const val SCORE_FRAME = 90f
    }
}
