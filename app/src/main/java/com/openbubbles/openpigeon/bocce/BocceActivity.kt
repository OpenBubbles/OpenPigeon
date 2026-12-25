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
    private lateinit var status: GameStatusLabel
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
    private var thrown: List<Bocce.Throw> = emptyList()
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
            RulesPopup.Section("Start an end","One player throws the small white jack past the center line, then rolls the first ball. If the jack stops short, throw it again."),
            RulesPopup.Section("Flick to roll","Flick the ringed ball up in portrait or right in landscape. A faster flick rolls farther. Bank off rails or knock other balls and the jack."),
            RulesPopup.Section("Farther away throws next","Each player has four balls. Whoever's closest ball is farther from the jack keeps throwing until they get closer or run out. The gold ring marks the closest ball."),
            RulesPopup.Section("Scoring","After all eight balls, the closest player scores one point for every ball nearer the jack than the other player's best. A tie scores nothing."),
            RulesPopup.Section("First to seven","Whoever scores throws the next jack. Your turn sends by itself when it's the other player's throw.")
        ),musicAssetPath="bocce/bocce.wav",placement=GameMenuPlacement.BOTTOM_END,existingButton=burger,onDarkModeChanged={ court.dark=it })
        menu.preloadSounds("bocce/ball.wav","bocce/rail.wav")
        court.onImpact = { rail, strength ->
            if (hasWindowFocus()) menu.playSound(if (rail) "bocce/rail.wav" else "bocce/ball.wav",strength*0.9f,0.94f+strength*0.12f)
        }
        menu.sheet.attachGameAvatar(home)
        menu.sheet.attachOpponentAvatar(away)
        burst = AvatarWinBurstController(root,home,away)
        status = GameStatusLabel(root,burst)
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
            if (turn == null) court.show(Bocce.FRESH,1,if (data["version"] == "1") "Older version: start a new game" else "Open the latest game")
            return
        }
        if (next.num <= (turn?.num ?: 0)) return
        val key = ++sequence
        attempt++
        thrown = emptyList()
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
        status.hide()
        val record = ipc.getTurnRecovery(session)
        val mine = seat == next.state.next && !next.finished
        if (record?.sendAttempted == true && mine) {
            court.show(next.state,left,"")
            recovery.showRetry()
            return
        }
        val saved = if (mine) Bocce.throws(next.state,record?.progress?.get("throws").orEmpty()).orEmpty() else emptyList()
        if (saved.isNotEmpty()) {
            // Throws already made this turn count, even if the game was closed while they rolled.
            thrown = saved
            val before = saved.dropLast(1).fold(next.state) { s,t -> s.land(t.balls) }
            court.show(before,left,"")
            play(before,saved.last(),"Resuming",key) { advance(it) }
        } else if (next.throws.isNotEmpty() && (data["sender"] != me || next.finished)) {
            court.show(next.before,left,"")
            replay(next,next.before,0,key)
        } else ready(next.state)
    }

    private fun replay(value: Bocce.Turn, state: Bocce.State, index: Int, key: Int) {
        val t = value.throws.getOrNull(index) ?: return ready(value.state)
        play(state,t,"Replay",key) { after ->
            court.show(after,seat.coerceAtLeast(1),"Replay")
            court.postDelayed({ if (alive && key == sequence) replay(value,after,index+1,key) },350)
        }
    }

    /** Rolls one throw, counts the points if it ended the end, then hands over the new board. */
    private fun play(state: Bocce.State, t: Bocce.Throw, text: String, key: Int, done: (Bocce.State) -> Unit) {
        val after = state.land(t.balls)
        fun next() { if (alive && key == sequence) done(after) }
        fun landed() {
            if (!alive || key != sequence) return
            if (after.end == state.end) return next()
            val score = after.blue-state.blue-after.red+state.red
            val side = seat.coerceAtLeast(1)
            val who = if (seat == 0) (if (score > 0) "Blue scores" else "Red scores") else if ((score > 0) == (side == 1)) "You score" else "They score"
            court.count(state,t.balls,if (score == 0) "Tied: no points" else "$who ${abs(score)}") { next() }
        }
        val path = Bocce.simulate(state.start(),t.vx,t.vy,court.impacts)
        if (path == null) landed() else court.play(state,path,t.balls,text) { landed() }
    }

    private fun ready(state: Bocce.State, note: String? = null) {
        val active = !state.finished && state.next==seat
        val left = if (active) state.left(seat) else 0
        val text = note ?: when {
            state.finished -> ""
            seat == 0 -> "Spectating..."
            active && state.jack -> "Flick the jack past the center line"
            active -> "Your throw: $left ${if (left==1) "ball" else "balls"} left"
            else -> ""
        }
        court.show(state,seat.coerceAtLeast(1),text,active)
        when {
            state.finished -> result(state)
            active || seat == 0 -> status.hide()
            else -> status.waiting()
        }
    }

    private fun result(state: Bocce.State) =
        status.result(if ((state.blue > state.red) == (seat != 2)) 1 else -1,seat == 0)

    private fun askRetry() {
        status.hide()
        recovery.showRetry()
    }

    private fun board() = thrown.fold(turn!!.state) { s,t -> s.land(t.balls) }

    private fun shoot(start: FloatArray, velocity: FloatArray) {
        if (turn == null) return
        val state = board()
        if (state.finished || state.next != seat) return
        val path = Bocce.simulate(start,velocity[0],velocity[1],court.impacts) ?: return ready(state)
        val t = Bocce.Throw(velocity[0],velocity[1],Bocce.rest(path,start.size/2))
        val short = state.jack && t.balls[1] >= Bocce.CENTER
        if (!short) {
            thrown = thrown+t
            ipc.saveTurnProgress(session,mapOf("throws" to thrown.joinToString("~") { it.encoded() }))
        }
        val key = sequence
        if (short) court.play(state,path,t.balls,"Rolling…") {
            if (alive && key == sequence) ready(state,"Too short: throw the jack again")
        } else play(state,t,"Rolling…",key) { advance(it) }
    }

    /** Keep throwing while it's still our turn, otherwise send everything thrown. */
    private fun advance(state: Bocce.State) {
        val value = turn ?: return
        if (!state.finished && state.next == seat) ready(state)
        else send(value.updates(state,thrown,seat,me,AvatarView.buildAvatarString()),false)
    }

    private fun retry() {
        val updates = ipc.getTurnRecovery(session)?.pendingUpdates
        if (!updates.isNullOrEmpty()) send(updates,true)
        else {
            recovery.hideRetry()
            val latest = ipc.getCurrentMessage(session)
            if (latest["num"] == current["num"]) { if (turn != null) advance(board()) } else receive(latest)
        }
    }

    private fun send(updates: Map<String,String>, retry: Boolean) {
        val base = turn ?: return
        val live = ipc.getCurrentMessage(session)
        if (live["num"] != base.num.toString() || live["id"] != current["id"]) {
            if (live.isNotEmpty()) receive(live) else askRetry()
            return
        }
        val msg = current + updates
        val value = Bocce.read(msg) ?: return askRetry()
        val key = ++attempt
        recovery.hideRetry()
        court.show(value.state,seat,"")
        if (value.finished) result(value.state)
        else {
            status.sending()
            menu.playGameSentPending()
        }
        val confirmed: () -> Unit = {
            runOnUiThread {
                if (alive && attempt==key && turn===base) {
                    attempt++
                    recovery.hideRetry()
                    turn = value
                    current = msg
                    thrown = emptyList()
                    sequence++
                    if (value.finished) result(value.state)
                    else {
                        menu.playGameSentConfirmed()
                        status.sentThenWaiting()
                    }
                }
            }
        }
        val ok = if (retry) ipc.retryPendingSend(session,confirmed) else ipc.updateSession(updates,session,confirmed)
        court.postDelayed({
            if (alive && attempt==key && turn===base) {
                val latest = ipc.getCurrentMessage(session)
                if ((latest["num"]?.toIntOrNull() ?: 0) >= value.num) receive(latest)
                else askRetry()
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
        status.destroy()
        burst.destroy()
        menu.destroy()
        ipc.releaseSession(session)
        ipc.disconnect()
        super.onDestroy()
    }
}
