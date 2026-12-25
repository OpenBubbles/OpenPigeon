package com.openbubbles.openpigeon.bocce

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.*

internal class BocceCourt(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val density = resources.displayMetrics.density
    private val red = 0xfffa605a.toInt()
    private val blue = 0xff4ba7ff.toInt()
    private val gold = 0xffffdc80.toInt()
    private val white = 0xfffffae8.toInt()
    private val launch = Matrix()
    private val inverse = Matrix()
    private val groove = Path()
    private var unit = 1f
    private var tracking: VelocityTracker? = null
    private var animation: ValueAnimator? = null
    private var balls = FloatArray(0)
    private var owners = ""
    private val turns = Array(9) { tilt(it) }
    private var counting: List<Int> = emptyList()
    private var clock = 0f
    private var clearing = 0f
    private var seat = 1
    private var end = 1
    private var scores = intArrayOf(0,0)
    private var interactive = false
    private var status = ""
    var dark = false
        set(value) { field = value; invalidate() }
    val impacts = FloatArray(Bocce.IMPACTS)
    var onImpact: (Boolean,Float) -> Unit = { _,_ -> }
    var onThrow: (FloatArray,FloatArray) -> Unit = { _,_ -> }

    fun show(state: Bocce.State, player: Int, text: String, enabled: Boolean = false) {
        stop()
        seat = player
        scores = intArrayOf(state.blue,state.red)
        end = if (state.finished) state.end-1 else state.end
        balls = if (enabled) state.start() else state.balls
        owners = if (enabled) state.thrown else state.owners
        interactive = enabled
        status = text
        invalidate()
    }

    /** Plays one throw. path comes from Bocce.simulate; rest is where the balls must end up. */
    fun play(state: Bocce.State, path: FloatArray, rest: FloatArray, text: String, done: () -> Unit) {
        stop()
        interactive = false
        status = text
        owners = state.thrown
        val count = rest.size/2
        val stride = count*3
        val last = path.size/stride-1
        balls = FloatArray(count*2) { path[it/2*3+it%2] }
        val spin = FloatArray(count) { path[it*3+2] }
        var played = 0
        val lastHit = intArrayOf(-4,-4)
        animation = ValueAnimator.ofFloat(0f,last.toFloat()).apply {
            duration = last*1000L/60
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                while (played < t.toInt()) {
                    played++
                    for (type in 0..1) {
                        val speed = impacts[2*played+type]
                        if (speed > 0.1f && played-lastHit[type] >= 3) {
                            lastHit[type] = played
                            onImpact(type==1, sqrt(speed/Bocce.MAX_SPEED).coerceAtMost(1f))
                        }
                    }
                }
                val frame = min(t.toInt(),last-1)
                fun at(i: Int) = path[frame*stride+i] + (path[(frame+1)*stride+i]-path[frame*stride+i])*(t-frame)
                for (i in 0 until count) {
                    val x = at(i*3)
                    val y = at(i*3+1)
                    val angle = at(i*3+2)
                    turn(turns[i],x-balls[i*2],y-balls[i*2+1],angle-spin[i],if (i==0) JACK else BALL)
                    balls[i*2] = x
                    balls[i*2+1] = y
                    spin[i] = angle
                }
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animator: Animator) {
                    animation = null
                    balls = rest
                    invalidate()
                    done()
                }
            })
            start()
        }
    }

    /** Counts the scoring balls one at a time, nearest first, then clears the court like Shuffleboard. */
    fun count(state: Bocce.State, settled: FloatArray, text: String, done: () -> Unit) {
        stop()
        interactive = false
        status = text
        balls = settled
        owners = state.thrown
        scores = intArrayOf(state.blue,state.red)
        val won = Bocce.scoring(settled,owners)
        counting = won
        var applied = 0
        val total = COUNT_DELAY + (if (won.isEmpty()) 500 else (won.size-1)*COUNT_STEP + COUNT_TIME) + COUNT_HOLD + COUNT_CLEAR
        animation = ValueAnimator.ofFloat(0f,total.toFloat()).apply {
            duration = total.toLong()
            interpolator = LinearInterpolator()
            addUpdateListener {
                clock = it.animatedValue as Float
                while (applied < won.size && clock >= COUNT_DELAY + applied*COUNT_STEP + COUNT_TIME*0.52f) {
                    scores[owners[won[applied]-1]-'1']++
                    applied++
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                }
                clearing = ((clock-(total-COUNT_CLEAR))/COUNT_CLEAR).coerceIn(0f,1f)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animator: Animator) {
                    animation = null
                    done()
                }
            })
            start()
        }
    }

    private fun counted(i: Int): Float {
        val at = counting.indexOf(i)
        return if (at < 0) 0f else ((clock-COUNT_DELAY-at*COUNT_STEP)/COUNT_TIME).coerceIn(0f,1f)
    }

    /** Rolls a 3x3 orientation by a move across the court plus spin about the vertical. */
    private fun turn(m: FloatArray, dx: Float, dy: Float, spin: Float, r: Float) {
        val roll = hypot(dx,dy)/r
        val angle = hypot(roll,spin)
        if (angle < 1e-5f) return
        val x = -dy/r/angle
        val y = dx/r/angle
        val z = spin/angle
        val c = cos(angle)
        val s = sin(angle)
        val k = 1-c
        val q = floatArrayOf(c+x*x*k,x*y*k-z*s,x*z*k+y*s, y*x*k+z*s,c+y*y*k,y*z*k-x*s, z*x*k-y*s,z*y*k+x*s,c+z*z*k)
        val old = m.copyOf()
        for (i in 0..2) for (j in 0..2) m[i*3+j] = q[i*3]*old[j]+q[i*3+1]*old[3+j]+q[i*3+2]*old[6+j]
    }

    private fun tilt(i: Int) = floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f).also { turn(it,cos(i*2.4f),sin(i*2.4f),i*0.7f,1.6f) }

    fun stop() {
        cancelTouch()
        animation?.removeAllListeners()
        animation?.cancel()
        animation = null
        counting = emptyList()
        clock = 0f
        clearing = 0f
    }

    private fun cancelTouch() {
        tracking?.recycle()
        tracking = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cancelTouch()
        val wide = w > h
        val top = if (wide) min(44*density,h*0.12f) else min(112*density,h*0.20f)
        val base = if (wide) min(30*density,h*0.08f) else min(64*density,h*0.18f)
        unit = if (wide) min((w-2*min(94*density,h*0.265f))/11.55f,(h-top-base)/5.55f) else min(w/5.55f,(h-top-base)/11.55f)
        launch.setTranslate(-Bocce.WIDTH/2,-Bocce.HEIGHT/2)
        launch.postScale(unit,unit)
        if (wide) launch.postRotate(90f)
        launch.postTranslate(w/2f,(h+top-base)/2)
        launch.invert(inverse)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!interactive || e.pointerCount != 1) {
            cancelTouch()
            return false
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val point = floatArrayOf(e.x,e.y)
                inverse.mapPoints(point)
                if (Bocce.distance(balls,balls.size/2-1,point[0],point[1]) > max(0.62f,28*density/unit)) return false
                cancelTouch()
                tracking = VelocityTracker.obtain().apply { addMovement(e) }
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val tracker = tracking ?: return false
                tracker.addMovement(e)
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    tracker.computeCurrentVelocity(1000)
                    val v = floatArrayOf(tracker.xVelocity,tracker.yVelocity)
                    inverse.mapVectors(v)
                    val shot = Bocce.flick(v[0],v[1])
                    cancelTouch()
                    if (shot != null) {
                        interactive = false
                        onThrow(balls.copyOf(),shot)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> cancelTouch()
        }
        return true
    }

    private fun fill(color: Int) {
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = color
    }

    private fun label(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int) {
        fill(color)
        p.textSize = size
        c.drawText(value,x,y-(p.ascent()+p.descent())/2,p)
    }

    private fun ring(c: Canvas, x: Float, y: Float, r: Float, color: Int, line: Float) {
        fill(color)
        p.style = Paint.Style.STROKE
        p.strokeWidth = line
        c.drawCircle(x,y,r,p)
    }

    private fun ball(c: Canvas, i: Int) {
        val eased = counted(i).let { it*it*(3-2*it) }
        val size = (1-0.5f*eased)*(1-clearing*clearing*(3-2*clearing))
        if (size < 0.01f) return
        c.save()
        c.translate(balls[i*2],balls[i*2+1])
        c.scale(size,size)
        val r = if (i==0) JACK else BALL
        val color = if (i==0) white else if (owners[i-1]=='1') blue else red
        fill(0x60091e20)
        c.drawCircle(0.02f,0.045f,r*1.06f,p)
        p.shader = RadialGradient(-r*0.32f,-r*0.42f,1.46f*r,intArrayOf(Color.WHITE,color,when(color) {
            blue -> 0xff11398c.toInt()
            red -> 0xff991c3a.toInt()
            else -> 0xffc5a960.toInt()
        }),floatArrayOf(0f,0.38f,1f),Shader.TileMode.CLAMP)
        p.alpha = 255
        c.drawCircle(0f,0f,r,p)
        // Engraved grooves turn with the ball, so you can see it roll.
        val m = turns[i]
        fill(if (i==0) 0x99907640.toInt() else 0xb0ffffff.toInt())
        p.style = Paint.Style.STROKE
        p.strokeWidth = r*0.085f
        groove.rewind()
        for (h in if (i==0) JACK_GROOVES else if (color==blue) BLUE_GROOVES else RED_GROOVES) {
            val w = sqrt(1-h*h)
            var drawing = false
            for (step in 0..36) {
                val a = step*PI.toFloat()/18
                val u = w*cos(a)
                val v = w*sin(a)
                if (m[6]*u+m[7]*v+m[8]*h > 0.05f) {
                    val x = r*(m[0]*u+m[1]*v+m[2]*h)
                    val y = r*(m[3]*u+m[4]*v+m[5]*h)
                    if (drawing) groove.lineTo(x,y) else groove.moveTo(x,y)
                    drawing = true
                } else drawing = false
            }
        }
        c.drawPath(groove,p)
        ring(c,0f,0f,r,0x800c2124.toInt(),0.015f)
        c.restore()
    }

    private fun points(c: Canvas) {
        for (i in counting) {
            val t = counted(i)
            if (t <= 0 || clearing >= 1) continue
            val grow = (t/0.7f).coerceAtMost(1f)
            val scale = if (grow < 0.8f) 0.25f+1.25f*grow/0.8f else 1.5f-0.5f*(grow-0.8f)/0.2f
            val at = floatArrayOf(balls[i*2],balls[i*2+1])
            launch.mapPoints(at)
            val size = unit*0.42f*scale
            val y = at[1]-unit*(0.16f+0.3f*(1-(1-t)*(1-t)))
            val alpha = ((t/0.22f).coerceAtMost(1f)*(1-clearing)*255).roundToInt()
            p.strokeJoin = Paint.Join.ROUND
            for (outline in listOf(true,false)) {
                fill(if (outline) Color.WHITE else if (owners[i-1]=='1') 0xff1766c4.toInt() else 0xffd22f3c.toInt())
                p.alpha = alpha
                p.textSize = size
                if (outline) { p.style = Paint.Style.STROKE; p.strokeWidth = size*0.18f }
                c.drawText("+1",at[0],y-(p.ascent()+p.descent())/2,p)
            }
            p.alpha = 255
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(if (dark) 0xff101e2b.toInt() else 0xff103b36.toInt())
        val wide = width > height
        val top = if (wide) min(44*density,height*0.12f) else min(112*density,height*0.20f)
        val u = min(top/(if (wide) 44 else 100),width/335f)
        val cx = width/2f
        // Landscape keeps the score on one row so the court gets the height.
        val pips = top*(if (wide) 0.55f else 0.76f)
        if (wide) {
            label(c,"END  $end",cx-40*u,pips,u*13,gold)
            label(c,"FIRST TO 7",cx+32*u,pips,u*12,0xffacd1c1.toInt())
        } else {
            label(c,"END  $end",cx,top*0.32f,u*12,gold)
            label(c,"FIRST TO 7",cx,pips,u*10,0xffacd1c1.toInt())
        }
        for (side in 0..1) {
            val who = if (side==0) seat else 3-seat
            val x = cx+(side*2-1)*(if (wide) 104 else 60)*u
            val color = if (who==1) blue else red
            label(c,scores[who-1].toString(),if (wide) cx+(side*2-1)*142*u else x,top*(if (wide) 0.55f else 0.43f),31*u,color)
            val used = owners.count { it == '0'+who }
            for (j in 0 until Bocce.EACH) {
                val dx = x+(j-1.5f)*10*u
                if (j<used) ring(c,dx,pips,2.8f*u,0x66ffffff,u)
                else { fill(color); c.drawCircle(dx,pips,3.2f*u,p) }
            }
        }
        c.save()
        c.concat(launch)
        fill(0x55000000)
        c.drawRoundRect(-0.25f,-0.18f,5.05f,11.13f,0.29f,0.29f,p)
        fill(white)
        p.shader = LinearGradient(-0.25f,0f,5.05f,0f,intArrayOf(0xff9b5432.toInt(),0xfff1bf79.toInt(),0xffb96f40.toInt(),0xfff3c584.toInt(),0xff95512b.toInt()),null,Shader.TileMode.CLAMP)
        c.drawRoundRect(-0.25f,-0.25f,5.05f,11.05f,0.28f,0.28f,p)
        fill(0xff553925.toInt())
        c.drawRoundRect(-0.07f,-0.07f,4.87f,10.87f,0.10f,0.10f,p)
        fill(if (dark) 0xff226258.toInt() else 0xff459c69.toInt())
        c.drawRect(0f,0f,4.8f,10.8f,p)
        fill(0x12ffffff)
        for (j in 0..10 step 2) c.drawRect(0f,j*0.9f,4.8f,(j+1)*0.9f,p)
        for (x in listOf(-0.15f,4.95f)) for (j in 0..10) {
            fill(0xff653d2b.toInt())
            c.drawCircle(x,0.4f+j,0.043f,p)
            fill(white)
            c.drawCircle(x,0.39f+j,0.026f,p)
        }
        fill(0x90fff7d3.toInt())
        p.strokeWidth = 0.026f
        for (y in listOf(1.12f,5.4f,8.6f)) c.drawLine(0f,y,4.8f,y,p)
        ring(c,2.4f,5.4f,0.62f,0x66fff7d3,0.028f)
        val count = balls.size/2
        val n = count - if (interactive) 1 else 0
        if (counting.isEmpty() && clearing == 0f && n>0) {
            ring(c,balls[0],balls[1],0.31f,gold,0.026f)
            ring(c,balls[0],balls[1],0.34f,0x66ffdc80,0.014f)
            if (n>1) {
                val nearest = (1 until n).minBy { Bocce.distance(balls,it) }
                ring(c,balls[0],balls[1],Bocce.distance(balls,nearest),0x55ffffff,0.021f)
                ring(c,balls[nearest*2],balls[nearest*2+1],0.25f,gold,0.031f)
            }
        }
        if (interactive) {
            val x = balls[balls.size-2]
            val y = balls.last()
            val r = if (count==1) JACK else BALL
            // Same breathing ring as Pool's ball in hand: 1.5 to 1.8 ball sizes, about every two seconds.
            val pulse = (sin(SystemClock.uptimeMillis()%2094/2094f*2*PI.toFloat())+1)/2
            ring(c,x,y,r*(1.5f+0.3f*pulse),0xb4ffffff.toInt(),0.047f)
            fill(0xfffffde6.toInt())
            p.style = Paint.Style.STROKE
            p.strokeWidth = 0.06f
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            groove.rewind()
            groove.moveTo(x-0.15f,y-0.50f)
            groove.lineTo(x,y-0.65f)
            groove.lineTo(x+0.15f,y-0.50f)
            c.drawPath(groove,p)
            p.strokeCap = Paint.Cap.BUTT
            postInvalidateOnAnimation()
        }
        for (i in 0 until count) ball(c,i)
        c.restore()
        points(c)
        val font = min(16*density,min(height*0.049f,width*0.044f))
        label(c,status,cx,height-(if (wide) min(15*density,height*0.04f) else min(32*density,height*0.075f)),font,white)
    }

    private companion object {
        const val JACK = 0.128f
        const val BALL = 0.19f
        val JACK_GROOVES = floatArrayOf(0f)
        val BLUE_GROOVES = floatArrayOf(-0.3f,0.3f)
        val RED_GROOVES = floatArrayOf(-0.6f,0f,0.6f)

        // Shuffleboard's score count timing
        const val COUNT_DELAY = 220
        const val COUNT_TIME = 440
        const val COUNT_STEP = 500
        const val COUNT_HOLD = 500
        const val COUNT_CLEAR = 320
    }
}
