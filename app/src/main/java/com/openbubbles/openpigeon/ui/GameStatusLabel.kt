package com.openbubbles.openpigeon.ui

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import com.openbubbles.openpigeon.settings.AvatarWinBurstController
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The centered "Sent", "WAITING FOR OPPONENT..." and win/loss label, with the same look and timing as Pool. */
class GameStatusLabel(private val root: FrameLayout, private val burst: AvatarWinBurstController) {
    private enum class Visual { Hidden, Sending, Waiting, Result }

    private val density = root.resources.displayMetrics.density
    private var visual = Visual.Hidden
    private var animator: ValueAnimator? = null
    private var step: Runnable? = null
    private val dim = View(root.context).apply {
        setBackgroundColor(Color.argb(115,0,0,0))
        visibility = View.GONE
    }
    private val label = TextView(root.context).apply {
        val pad = (10*density).roundToInt()
        setPadding(pad,pad,pad,pad)
        gravity = Gravity.CENTER
        maxLines = 1
        visibility = View.GONE
        background = GradientDrawable().apply {
            setColor(0xBB000000.toInt())
            cornerRadius = 14*density
        }
    }

    init {
        root.addView(dim,FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(label,FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,FrameLayout.LayoutParams.WRAP_CONTENT,Gravity.CENTER))
    }

    fun hide() {
        stop()
        visual = Visual.Hidden
        label.visibility = View.GONE
        burst.clear()
        dim(false)
    }

    /** "Sent" with no check yet. */
    fun sending() {
        begin(Visual.Sending)
        put(SENT,width(SENT_CHECK))
    }

    /** "Sent ✔" for a second, then it widens into the waiting text. */
    fun sentThenWaiting() {
        begin(Visual.Sending)
        val from = width(SENT_CHECK)
        put(SpannableString(SENT_CHECK).apply {
            setSpan(ForegroundColorSpan(0xFF7257D8.toInt()),5,6,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        },from)
        later(1000) {
            visual = Visual.Waiting
            dim(true)
            put("$WAITING.",from,0x00FFFFFF)
            animate(from,width("$WAITING..."),420,{ size(it) }) {
                animate(0,255,180,{ label.setTextColor((it shl 24) or 0x00FFFFFF) }) { dots(1) }
            }
        }
    }

    fun waiting() {
        if (visual == Visual.Waiting) return
        begin(Visual.Waiting)
        put("$WAITING.",width("$WAITING..."))
        dots(1)
    }

    /** result: 1 when the left player won, -1 when they lost. */
    fun result(result: Int, spectating: Boolean) {
        begin(Visual.Result)
        val text = when {
            spectating -> if (result > 0) "Player 1 Wins!" else "Player 2 Wins!"
            result > 0 -> "You Win!"
            else -> "You Lose!"
        }
        put(text,width(text),if (spectating || result > 0) Color.rgb(255,214,0) else Color.rgb(255,51,51))
        dim(true)
        burst.show(result,dim,label)
        label.bringToFront()
    }

    fun destroy() = stop()

    private fun begin(next: Visual) {
        stop()
        visual = next
    }

    private fun stop() {
        step?.let { label.removeCallbacks(it) }
        step = null
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
    }

    private fun put(text: CharSequence, width: Int, color: Int = Color.WHITE) {
        size(width)
        label.text = text
        label.setTextColor(color)
        label.visibility = View.VISIBLE
        label.bringToFront()
    }

    private fun width(text: String) = ceil(label.paint.measureText(text)+label.paddingLeft+label.paddingRight).toInt()

    private fun size(width: Int) {
        label.layoutParams = label.layoutParams.apply { this.width = width }
    }

    private fun later(delay: Long, block: () -> Unit) {
        step = Runnable { step = null; block() }.also { label.postDelayed(it,delay) }
    }

    private fun dots(count: Int) {
        label.text = WAITING+".".repeat(count)
        later(900) { dots(count%3+1) }
    }

    private fun animate(from: Int, to: Int, time: Long, update: (Int) -> Unit, end: () -> Unit) {
        animator = ValueAnimator.ofInt(from,to).apply {
            duration = time
            addUpdateListener { update(it.animatedValue as Int) }
            doOnEnd { animator = null; end() }
            start()
        }
    }

    private fun dim(show: Boolean) {
        dim.animate().cancel()
        if (show) {
            // Cover the padding kept clear for the status and navigation bars too.
            dim.layoutParams = (dim.layoutParams as FrameLayout.LayoutParams).apply {
                setMargins(-root.paddingLeft,-root.paddingTop,-root.paddingRight,-root.paddingBottom)
            }
            if (dim.visibility != View.VISIBLE) {
                dim.alpha = 0f
                dim.visibility = View.VISIBLE
            }
            dim.bringToFront()
            label.bringToFront()
            dim.animate().alpha(1f).setDuration(180).start()
        } else if (dim.visibility == View.VISIBLE) {
            dim.animate().alpha(0f).setDuration(160).withEndAction { dim.visibility = View.GONE }.start()
        }
    }

    private companion object {
        const val SENT = "Sent"
        const val SENT_CHECK = "Sent ✔"
        const val WAITING = "WAITING FOR OPPONENT"
    }
}
