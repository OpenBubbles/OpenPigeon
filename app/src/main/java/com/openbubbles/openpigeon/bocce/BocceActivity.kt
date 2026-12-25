package com.openbubbles.openpigeon.bocce

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.graphics.BitmapFactory
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.openbubbles.openpigeon.godot.GameSessionIPC
import com.openbubbles.openpigeon.settings.*
import com.openbubbles.openpigeon.ui.*
import java.lang.ref.WeakReference
import kotlin.math.*

class BocceActivity : AppCompatActivity() {
    private val session by lazy { intent.getStringExtra("SESSION").orEmpty() }
    private lateinit var ipc: GameSessionIPC
    private lateinit var menu: GameMenuController
    private lateinit var recovery: TurnRecoveryOverlayController
    private lateinit var burst: AvatarWinBurstController
    private lateinit var court: BocceCourt
    private lateinit var home: FrameLayout
    private lateinit var away: FrameLayout
    private lateinit var you: TextView
    private var current: Map<String,String> = emptyMap()
    private var turn: Bocce.Turn? = null
    private var me = ""
    private var seat = 0
    private var attempt = 0
    private var sequence = 0
    private val alive get() = !isFinishing && !isDestroyed

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        supportActionBar?.hide()
        enableEdgeToEdge()
        val root = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val pad = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(pad.left,pad.top,pad.right,pad.bottom)
            insets
        }
        court = BocceCourt(this)
        root.addView(court)
        fun anchor(side: Int) = FrameLayout(this).also {
            root.addView(it,FrameLayout.LayoutParams(1,1,Gravity.TOP or side))
            it.addOnLayoutChangeListener { anchor,l,_,r,_,oldL,_,oldR,_ ->
                if (r-l != oldR-oldL) AvatarView.configureTallAnchor(anchor as FrameLayout)
            }
        }
        home = anchor(Gravity.LEFT)
        away = anchor(Gravity.RIGHT)
        you = TextView(this).apply {
            text = "You"
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            setTypeface(typeface,android.graphics.Typeface.BOLD)
        }
        root.addView(you,FrameLayout.LayoutParams(1,1,Gravity.TOP or Gravity.LEFT))
        val dp = resources.displayMetrics.density
        fun button(side: Int, name: String) = ImageButton(this).apply {
            contentDescription = name
            background = null
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            val edge = (48*dp).roundToInt()
            val margin = (8*dp).roundToInt()
            root.addView(this,FrameLayout.LayoutParams(edge,edge,Gravity.BOTTOM or side).apply { setMargins(margin,0,margin,margin) })
        }
        val burger = button(Gravity.RIGHT,"Menu")
        val rules = button(Gravity.LEFT,"Rules")
        val settings = button(Gravity.RIGHT,"Settings")
        for (item in listOf(rules,settings)) {
            item.setImageBitmap(assets.open("global/${item.contentDescription.toString().lowercase()}.png").use { BitmapFactory.decodeStream(it) })
            item.setOnClickListener { if (item===rules) menu.openRules() else menu.openSettings() }
        }
        court.addOnLayoutChangeListener { _,l,t,r,b,_,_,_,_ ->
            val h = b-t
            val w = r-l
            val wide = w>h
            val header = min(112*dp,h*(if (wide) 0.275f else 0.20f))
            burger.visibility = if (wide) View.GONE else View.VISIBLE
            for (item in listOf(rules,settings)) {
                item.visibility = if (wide) View.VISIBLE else View.GONE
                val lp = item.layoutParams as FrameLayout.LayoutParams
                lp.width = max(48*dp,min(60*dp,h*0.135f)).roundToInt()
                lp.height = lp.width
                val side = ((min(94*dp,h*0.265f)-lp.width)/2).roundToInt().coerceAtLeast(0)
                lp.setMargins(side,0,side,side)
                item.layoutParams = lp
            }
            val unit = min(header/100,w/335f)
            for (a in listOf(home,away,you)) {
                val lp = a.layoutParams as FrameLayout.LayoutParams
                lp.width = (64*unit).roundToInt()
                lp.height = ((if (a===you) 18 else 44)*unit).roundToInt()
                lp.topMargin = ((if (a===you) 1 else 44)*unit).roundToInt()
                lp.leftMargin = if (wide) ((min(94*dp,h*0.265f)-lp.width)/2).roundToInt() else (13*unit).roundToInt()
                lp.rightMargin = lp.leftMargin
                a.layoutParams = lp
            }
            you.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,12*unit)
        }
        menu = GameMenuController(this,root,"bocce","Bocce",listOf(
            RulesPopup.Section("Flick to roll","Start on the ringed ball. Flick up in portrait or right in landscape. A faster flick rolls farther. Bank off rails or knock other balls and the white jack."),
            RulesPopup.Section("Four balls each","Alternate throws. After eight balls, the closest team scores one point for every ball nearer the jack than the other team's closest ball. Equal closest distances score zero."),
            RulesPopup.Section("First to seven","The gold ring marks the closest ball. Each throw sends automatically. The next end starts with a fresh jack.")
        ),musicAssetPath="bocce/bocce.wav",placement=GameMenuPlacement.BOTTOM_END,existingButton=burger,onDarkModeChanged={ court.dark=it })
        menu.preloadSounds("bocce/ball.wav","bocce/rail.wav")
        court.onImpact = { rail, strength ->
            if (hasWindowFocus()) menu.playSound(if (rail) "bocce/rail.wav" else "bocce/ball.wav",strength*0.9f,0.94f+strength*0.12f)
        }
        menu.sheet.attachGameAvatar(home)
        menu.sheet.attachOpponentAvatar(away)
        burst = AvatarWinBurstController(root,home,away)
        recovery = attachTurnRecoveryOverlay(root) { retry() }
        court.onThrow = ::shoot
        val ref = WeakReference(this)
        ipc = GameSessionIPC(applicationContext) { service ->
            val game = ref.get() ?: return@GameSessionIPC
            if (!game.alive) return@GameSessionIPC
            val id = game.session
            game.me = service.getSenderUUID(id)
            service.setSuppressNotifications(id,true)
            service.onMessageUpdated(id) { data ->
                ref.get()?.runOnUiThread { ref.get()?.receive(data) }
            }
            game.receive(service.getCurrentMessage(id))
        }
    }

    private fun receive(data: Map<String,String>) {
        if (!alive) return
        val next = Bocce.read(data)
        if (next == null || me.isBlank()) {
            if (turn == null) court.show(Bocce.Turn(1,0,0,Bocce.rack(1)),1,"Open the latest game")
            return
        }
        if (next.num <= (turn?.num ?: 0)) return
        val key = ++sequence
        attempt++
        current = data
        turn = next
        seat = when {
            data["player2"] == me -> 2
            data["player1"] == me || next.num == 1 -> 1
            else -> 0
        }
        val left = seat.coerceAtLeast(1)
        you.visibility = if (seat == 0) View.INVISIBLE else View.VISIBLE
        menu.sheet.setGameAvatarRefreshEnabled(seat != 0)
        if (seat == 0) (home.getChildAt(0) as? AvatarView)?.applyFromOpponentString(data["avatar1"].orEmpty())
        data["avatar${3-left}"]?.let { menu.sheet.applyOpponentAvatarString(it) }
        recovery.hideRetry()
        val record = ipc.getTurnRecovery(session)
        if (record?.sendAttempted == true && seat == next.next && !next.finished) {
            court.show(next,left,"Send pending")
            recovery.showRetry()
            return
        }
        val saved = record?.progress?.get("roll")?.split(',')
        if (saved?.size == 2 && seat == next.next && !next.finished) {
            val x = saved[0].toFloatOrNull()
            val y = saved[1].toFloatOrNull()
            if (x != null && y != null && x.isFinite() && y < 0 && hypot(x,y) <= 12.51f) {
                court.show(next,left,"Resuming",nextEnd=true)
                shoot(Bocce.launch(next.court()),floatArrayOf(x,y))
                return
            }
        }
        val replay = if (data["sender"] != me || next.finished) next.playback(data["replay"].orEmpty(),court.impacts) else null
        if (replay != null) {
            val score = if (next.shots%8==0) Bocce.points(next.balls) else 0
            val before = Bocce.Turn(next.num-1,next.blue-max(0,score),next.red+min(0,score),replay.copyOf(next.balls.size-2))
            court.show(before,left,"",nextEnd=true)
            court.play(replay,next.balls.size,"Replay") { settled(next,key) }
        } else ready(next)
    }

    private fun settled(value: Bocce.Turn, key: Int) {
        if (!alive || key != sequence) return
        if (value.shots%8 != 0) {
            ready(value)
            return
        }
        val score = Bocce.points(value.balls)
        val text = if (score == 0) "Tied end" else (if (score>0) "Blue" else "Red")+"  +"+abs(score)
        court.show(value,seat.coerceAtLeast(1),text)
        court.postDelayed({ if (alive && key==sequence) ready(value) },1600)
    }

    private fun ready(value: Bocce.Turn) {
        val active = !value.finished && value.next==seat
        val winner = if (value.blue > value.red) 1 else 2
        val text = when {
            value.finished && seat == 0 -> if (winner==1) "Blue wins!" else "Red wins!"
            value.finished -> if (seat==winner) "You win!" else "You lose"
            seat == 0 -> "Spectating"
            active -> "Flick up to roll"
            else -> "Waiting for opponent…"
        }
        court.show(value,seat.coerceAtLeast(1),text,active,true)
        if (value.finished) burst.show(if (winner==seat.coerceAtLeast(1)) 1 else -1)
    }

    private fun shoot(start: FloatArray, velocity: FloatArray) {
        val value = turn ?: return
        if (value.finished || value.next != seat) return
        val key = sequence
        val path = Bocce.simulate(start,velocity[0],velocity[1],court.impacts) ?: return ready(value)
        ipc.saveTurnProgress(session,mapOf("roll" to velocity.joinToString(",")))
        val last = path.copyOfRange(path.size-start.size,path.size)
        val updates = value.updates(last,start,velocity,me,AvatarView.buildAvatarString())
        court.play(path,start.size,"Rolling…") {
            if (alive && sequence==key) send(updates,false)
        }
    }

    private fun retry() {
        val updates = ipc.getTurnRecovery(session)?.pendingUpdates
        if (!updates.isNullOrEmpty()) send(updates,true)
        else {
            recovery.hideRetry()
            val latest = ipc.getCurrentMessage(session)
            if (latest["num"] == current["num"]) turn?.let { ready(it) } else receive(latest)
        }
    }

    private fun send(updates: Map<String,String>, retry: Boolean) {
        val base = turn ?: return
        val live = ipc.getCurrentMessage(session)
        if (live["num"] != base.num.toString() || live["id"] != current["id"]) {
            if (live.isNotEmpty()) receive(live) else ready(base)
            return
        }
        val msg = current + updates
        val value = Bocce.read(msg) ?: return ready(base)
        val key = ++attempt
        recovery.hideRetry()
        court.show(value,seat,"Sending…")
        val confirmed: () -> Unit = {
            runOnUiThread {
                if (alive && attempt==key && turn===base) {
                    attempt++
                    recovery.hideRetry()
                    turn = value
                    current = msg
                    val token = ++sequence
                    menu.playGameSentConfirmed()
                    court.show(value,seat,"Sent ✓")
                    court.postDelayed({ settled(value,token) },700)
                }
            }
        }
        menu.playGameSentPending()
        val ok = if (retry) ipc.retryPendingSend(session,confirmed) else ipc.updateSession(updates,session,confirmed)
        court.postDelayed({
            if (alive && attempt==key && turn===base) {
                val latest = ipc.getCurrentMessage(session)
                if ((latest["num"]?.toIntOrNull() ?: 0) >= value.num) receive(latest)
                else recovery.showRetry()
            }
        },if (ok) 8500L else 0L)
    }

    override fun onResume() {
        super.onResume()
        menu.onResume()
        ipc.setSuppressNotifications(session,true)
    }

    override fun onPause() {
        menu.onPause()
        ipc.setSuppressNotifications(session,false)
        super.onPause()
    }

    override fun onDestroy() {
        court.stop()
        burst.destroy()
        menu.destroy()
        ipc.releaseSession(session)
        ipc.disconnect()
        super.onDestroy()
    }
}
