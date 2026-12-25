package com.openbubbles.openpigeon.bocce

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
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
    private var unit = 1f
    private var tracking: VelocityTracker? = null
    private var aim: FloatArray? = null
    private var animation: ValueAnimator? = null
    private var balls = Bocce.rack(1)
    private var seat = 1
    private var end = 1
    private var shots = 0
    private var scores = intArrayOf(0,0)
    private var interactive = false
    private var status = ""
    var dark = false
        set(value) { field = value; invalidate() }
    val impacts = FloatArray(2*361)
    var onImpact: (Boolean,Float) -> Unit = { _,_ -> }
    var onThrow: (FloatArray,FloatArray) -> Unit = { _,_ -> }

    fun show(turn: Bocce.Turn, player: Int, text: String, enabled: Boolean = false, nextEnd: Boolean = false) {
        stop()
        seat = player
        scores = intArrayOf(turn.blue,turn.red)
        end = if (nextEnd) turn.end else max(1,(turn.shots+7)/8)
        shots = if (!nextEnd && turn.shots > 0 && turn.shots%8 == 0) 8 else turn.shots%8
        balls = when {
            enabled -> Bocce.launch(turn.court())
            nextEnd -> turn.court()
            else -> turn.balls
        }
        interactive = enabled
        status = text
        invalidate()
    }

    fun play(path: FloatArray, stride: Int, text: String, done: () -> Unit) {
        stop()
        interactive = false
        status = text
        val last = path.size/stride-1
        balls = path.copyOf(stride)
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
                        val impulse = impacts[2*played+type]
                        if (impulse > 0.025f && played-lastHit[type] >= 3) {
                            lastHit[type] = played
                            onImpact(type==1, sqrt(impulse/0.8f).coerceAtMost(1f))
                        }
                    }
                }
                val frame = min(t.toInt(),last-1)
                val k = frame*stride
                for (i in balls.indices) balls[i] = path[k+i] + (path[k+i+stride]-path[k+i])*(t-frame)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animator: Animator) { done() }
            })
            start()
        }
    }

    fun stop() {
        cancelTouch()
        animation?.removeAllListeners()
        animation?.cancel()
        animation = null
    }

    private fun cancelTouch() {
        tracking?.recycle()
        tracking = null
        aim = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cancelTouch()
        val wide = w > h
        val top = if (wide) min(78*density,h*0.21f) else min(112*density,h*0.20f)
        val base = if (wide) top else min(64*density,h*0.18f)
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
                tracker.computeCurrentVelocity(1000)
                val v = floatArrayOf(tracker.xVelocity,tracker.yVelocity)
                inverse.mapVectors(v)
                val shot = Bocce.flick(v[0],v[1])
                aim = shot
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    cancelTouch()
                    if (shot != null) {
                        interactive = false
                        onThrow(balls.copyOf(),shot)
                    }
                }
                invalidate()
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
        val x = balls[i*2]
        val y = balls[i*2+1]
        val r = if (i==0) 0.128f else 0.19f
        val color = when { i==0 -> white; i%2==1 -> blue; else -> red }
        fill(0x60091e20)
        c.drawCircle(x+0.02f,y+0.045f,r*1.06f,p)
        p.shader = RadialGradient(x-r*0.32f,y-r*0.42f,1.46f*r,intArrayOf(Color.WHITE,color,when(color) {
            blue -> 0xff11398c.toInt()
            red -> 0xff991c3a.toInt()
            else -> 0xffc5a960.toInt()
        }),floatArrayOf(0f,0.38f,1f),Shader.TileMode.CLAMP)
        p.alpha = 255
        c.drawCircle(x,y,r,p)
        ring(c,x,y,r,0x800c2124.toInt(),0.015f)
        if (i>0) {
            ring(c,x,y,r*0.66f,0x88ffffff.toInt(),0.013f)
            if (i%2==0) ring(c,x,y,r*0.52f,0x88ffffff.toInt(),0.013f)
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(if (dark) 0xff101e2b.toInt() else 0xff103b36.toInt())
        val wide = width > height
        val top = if (wide) min(78*density,height*0.21f) else min(112*density,height*0.20f)
        val u = min(top/(if (wide) 80 else 100),width/335f)
        val cx = width/2f
        label(c,"END  $end",cx,top*0.32f,u*12,gold)
        label(c,"FIRST TO 7",cx,top*0.76f,u*10,0xffacd1c1.toInt())
        for (side in 0..1) {
            val who = if (side==0) seat else 3-seat
            val x = cx+(side*2-1)*60*u
            val color = if (who==1) blue else red
            label(c,scores[who-1].toString(),x,top*0.43f,31*u,color)
            for (j in 0..3) {
                val dx = x+(j-1.5f)*10*u
                if (2*j+who<=shots) ring(c,dx,top*0.76f,2.8f*u,0x66ffffff,u)
                else { fill(color); c.drawCircle(dx,top*0.76f,3.2f*u,p) }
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
        ring(c,balls[0],balls[1],0.31f,gold,0.026f)
        ring(c,balls[0],balls[1],0.34f,0x66ffdc80,0.014f)
        val count = balls.size/2
        val n = count - if (interactive) 1 else 0
        if (n>1) {
            val nearest = (1 until n).minBy { Bocce.distance(balls,it) }
            ring(c,balls[0],balls[1],Bocce.distance(balls,nearest),0x55ffffff,0.021f)
            ring(c,balls[nearest*2],balls[nearest*2+1],0.25f,gold,0.031f)
        }
        if (interactive) {
            val x = balls[balls.size-2]
            val y = balls.last()
            ring(c,x,y,0.38f,0xbaffffff.toInt(),0.035f)
            val v = aim
            if (v != null) {
                fill(white)
                for (i in 1..12) c.drawCircle(x+v[0]*i*0.02f,y+v[1]*i*0.02f,0.04f,p)
            } else {
                fill(0xccfffde6.toInt())
                p.strokeWidth = 0.045f
                for (dir in listOf(-1,1)) c.drawLine(x+dir*0.13f,y-0.53f,x,y-0.66f,p)
            }
        }
        for (i in 0 until count) ball(c,i)
        c.restore()
        val title = if (interactive && wide) "Flick right to roll" else status
        val font = min(16*density,min(height*0.049f,width*0.044f))
        label(c,title,cx,height-(if (wide) top/2 else min(32*density,height*0.075f)),font,white)
    }
}
