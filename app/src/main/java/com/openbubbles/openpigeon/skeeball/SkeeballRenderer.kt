package com.openbubbles.openpigeon.skeeball

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Draws the lane and score, turns swipes into rolls and plays them back. */
internal class SkeeballRenderer(context: Context) : View(context) {
    private val scene = SkeeballScene()
    private val density = resources.displayMetrics.density
    private var backgroundBitmap: Bitmap? = null

    private var velocityTracker: VelocityTracker? = null
    private var animator: ValueAnimator? = null

    private var state = SkeeballState()
    private var leftPlayer = 1
    private var interactive = false

    private var currentRoll: SkeeballRoll? = null
    private var pathFrame = 0f

    /** Frames since the ball stopped, negative while it's still moving. */
    private var framesAfterStop = 0f
    private var fadeOut = 0f

    var onRoll: (String) -> Unit = {}
    var onImpact: (Boolean, Float) -> Unit = { _, _ -> }

    var darkMode = false
        set(value) {
            field = value
            backgroundBitmap = null
            invalidate()
        }

    fun show(newState: SkeeballState, player: Int, canPlay: Boolean) {
        stop()
        state = newState
        leftPlayer = player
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
        currentRoll = null
        interactive = false
    }

    fun play(roll: SkeeballRoll, player: Int, onFinished: () -> Unit) {
        show(roll.before, player, false)
        currentRoll = roll
        framesAfterStop = 0f
        pathFrame = 0f
        fadeOut = 0f

        val lastFrame = roll.path.size / SkeeballRoll.STRIDE - 1
        val holdFrames = 42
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

                val stateOffset = (pathFrame.toInt() + 1) * SkeeballRoll.STRIDE - 1
                if (!hasHit && roll.path[stateOffset] != 0f) {
                    hasHit = true
                    onImpact(false, 0.58f)
                }
                if (time >= lastFrame && !hasStopped) {
                    hasStopped = true
                    if (!hasHit) {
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
                val move = SkeeballRules.moveFromSwipe(
                    tracker.xVelocity / span,
                    -tracker.yVelocity / span,
                    state.version,
                )
                cancelTouch()
                if (move != null) {
                    interactive = false
                    onRoll(move)
                }
            }

            MotionEvent.ACTION_CANCEL -> cancelTouch()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(getBackgroundBitmap(), 0f, 0f, null)

        val roll = currentRoll
        if (roll != null) {
            drawRoll(canvas, roll)
        } else {
            drawWaitingBoard(canvas)
        }
        drawHud(canvas, roll)
    }

    private fun getBackgroundBitmap(): Bitmap {
        backgroundBitmap?.let { return it }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        scene.drawBackground(Canvas(bitmap), width.toFloat(), height.toFloat(), darkMode)
        backgroundBitmap = bitmap
        return bitmap
    }

    private fun drawRoll(canvas: Canvas, roll: SkeeballRoll) {
        val path = roll.path
        val lastFrame = path.size / SkeeballRoll.STRIDE - 1
        val frame = min(lastFrame, pathFrame.toInt())
        val offset = frame * SkeeballRoll.STRIDE
        val nextOffset = if (frame == lastFrame) offset else offset + SkeeballRoll.STRIDE

        fun valueAt(index: Int): Float {
            return path[offset + index] + (path[nextOffset + index] - path[offset + index]) * (pathFrame - frame)
        }

        scene.drawBall(
            canvas,
            valueAt(0),
            valueAt(1),
            valueAt(2),
            state.nextPlayer,
            valueAt(1) / SkeeballScene.BALL_RADIUS,
            1f - fadeOut,
            path[offset + 3].toInt(),
        )
    }

    private fun drawWaitingBoard(canvas: Canvas) {
        if (!interactive) return

        val pulse = sin((SystemClock.uptimeMillis() % 1500) * 2 * PI / 1500).toFloat()
        val radius = max(21 * density, scene.startRadius * 1.5f)
        scene.drawRing(canvas, scene.centerX, scene.startY, radius * (1f + 0.08f * pulse), 0xDDFFFFFF.toInt(), 2 * density)
        scene.drawBall(canvas, 0f, 0f, SkeeballScene.BALL_RADIUS, state.nextPlayer, 0f)
        postInvalidateOnAnimation()
    }

    private fun drawHud(canvas: Canvas, roll: SkeeballRoll?) {
        val isLandscape = width > height
        val unit = min(density, min(width / 355f, height / (if (isLandscape) 360f else 590f)))
        val top = min(height * 0.084f, 53 * unit)

        scene.drawLabel(canvas, "ROUND  ${min(SkeeballRules.ROUNDS, state.round)}", scene.centerX, top, 13 * unit, scene.gold)

        for (side in 0..1) {
            val player = if (side == 0) leftPlayer else 3 - leftPlayer
            val x = scene.centerX + (side * 2 - 1) * 76 * unit
            drawScore(canvas, roll, player, x, top, unit)
            drawBallsLeft(canvas, roll, player, x, top, unit)
        }

        if (interactive) {
            val y = height - min(35 * unit, height * 0.058f)
            scene.drawLabel(canvas, "Flick up to roll", scene.centerX, y, 17 * unit, scene.white)
        }
        if (roll != null && framesAfterStop >= 0f && roll.points > 0) {
            val y = height * 0.91f - framesAfterStop * unit
            scene.drawLabel(canvas, "+${roll.points}", scene.centerX, y, 20 * unit, scene.gold)
        }
    }

    private fun drawScore(canvas: Canvas, roll: SkeeballRoll?, player: Int, x: Float, top: Float, unit: Float) {
        val shownState = if (roll != null && fadeOut == 1f) roll.after else state
        scene.drawLabel(canvas, shownState.score(player).toString(), x, top - 5 * unit, 22 * unit, scene.playerColor(player))
    }

    private fun drawBallsLeft(canvas: Canvas, roll: SkeeballRoll?, player: Int, x: Float, top: Float, unit: Float) {
        val perTurn = state.ballsPerTurn
        val rolled = if (state.isFinished) {
            2 * perTurn
        } else {
            state.ballsRolled + if (roll != null && fadeOut == 1f) 1 else 0
        }
        val used = (rolled - (player - 1) * perTurn).coerceIn(0, perTurn)
        drawDots(canvas, perTurn, used, x, top + 12 * unit, scene.playerColor(player), unit)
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
}
