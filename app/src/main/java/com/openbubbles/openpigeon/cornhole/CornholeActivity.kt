package com.openbubbles.openpigeon.cornhole

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.openbubbles.openpigeon.godot.GameSessionIPC
import com.openbubbles.openpigeon.settings.AvatarView
import com.openbubbles.openpigeon.settings.AvatarWinBurstController
import com.openbubbles.openpigeon.settings.SettingScope
import com.openbubbles.openpigeon.settings.SettingsSheet
import com.openbubbles.openpigeon.ui.GameMenuController
import com.openbubbles.openpigeon.ui.GameMenuPlacement
import com.openbubbles.openpigeon.ui.RulesPopup
import com.openbubbles.openpigeon.ui.TurnRecoveryOverlayController
import com.openbubbles.openpigeon.ui.attachTurnRecoveryOverlay
import java.lang.ref.WeakReference
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class CornholeActivity : AppCompatActivity() {
    private val sessionId by lazy { intent.getStringExtra("SESSION").orEmpty() }
    private lateinit var gameSessionIPC: GameSessionIPC

    private lateinit var rootFrame: FrameLayout
    private lateinit var renderer: CornholeRenderer
    private lateinit var gameMenu: GameMenuController
    private lateinit var turnRecoveryOverlay: TurnRecoveryOverlayController
    private lateinit var avatarWinBurstController: AvatarWinBurstController

    private lateinit var myAvatarAnchor: FrameLayout
    private lateinit var opponentAvatarAnchor: FrameLayout
    private lateinit var youLabel: TextView
    private lateinit var menuButton: ImageButton
    private lateinit var rulesButton: ImageButton
    private lateinit var settingsButton: ImageButton

    private lateinit var statusDimView: View
    private lateinit var stateLabel: TextView
    private var waitingDots = 1

    private val waitingDotsRunnable = object : Runnable {
        override fun run() {
            stateLabel.text = TEXT_WAITING_BASE + ".".repeat(waitingDots)
            waitingDots = waitingDots % 3 + 1
            stateLabel.postDelayed(this, 900)
        }
    }

    private var senderId = ""
    private var currentMessage: Map<String, String> = emptyMap()

    /** 1 or 2, or 0 while spectating. */
    private var myPlayer = 0

    /** The state from the latest message, before any throws made this turn. */
    private var turnState: CornholeState? = null

    /** The state on screen, including throws made this turn. */
    private var localState: CornholeState? = null
    private var turnMoves = ""

    // Callbacks compare these to tell whether a newer turn or send has replaced them.
    private var turnSequence = 0
    private var sendAttempt = 0

    private val messageNumber: Int
        get() = currentMessage["num"]?.toIntOrNull() ?: 0

    /** The player shown on the left. */
    private val leftPlayer: Int
        get() = myPlayer.coerceAtLeast(1)

    private val isActive: Boolean
        get() = !isFinishing && !isDestroyed

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        supportActionBar?.hide()
        enableEdgeToEdge()

        rootFrame = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        setContentView(rootFrame)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { view, insets ->
            val safeArea = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(safeArea.left, safeArea.top, safeArea.right, safeArea.bottom)
            insets
        }

        renderer = CornholeRenderer(this)
        rootFrame.addView(renderer)

        createAvatarHud()
        createStateLabel()
        createMenuButtons()

        renderer.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            layoutHud(right - left, bottom - top)
        }

        setupGameMenu()
        setupTurnRecoveryOverlay()

        renderer.onThrow = ::handleThrow
        renderer.onImpact = ::playImpactSound

        startGameSession()
    }

    private fun createAvatarHud() {
        myAvatarAnchor = createAvatarAnchor(Gravity.LEFT)
        opponentAvatarAnchor = createAvatarAnchor(Gravity.RIGHT)

        youLabel = TextView(this).apply {
            text = "You"
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
        }
        rootFrame.addView(youLabel, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT))
    }

    private fun createAvatarAnchor(side: Int): FrameLayout {
        val anchor = FrameLayout(this)
        rootFrame.addView(anchor, FrameLayout.LayoutParams(1, 1, Gravity.TOP or side))

        anchor.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                AvatarView.configureTallAnchor(anchor)
            }
        }
        return anchor
    }

    private fun createStateLabel() {
        val density = resources.displayMetrics.density

        statusDimView = View(this).apply {
            setBackgroundColor(Color.argb(115, 0, 0, 0))
            visibility = View.GONE
        }
        rootFrame.addView(
            statusDimView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        stateLabel = TextView(this).apply {
            background = GradientDrawable().apply {
                setColor(0xBB000000.toInt())
                cornerRadius = 14 * density
            }
            val padding = (10 * density).roundToInt()
            setPadding(padding, padding, padding, padding)
            gravity = Gravity.CENTER
            isSingleLine = true
            visibility = View.GONE
        }
        rootFrame.addView(
            stateLabel,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
    }

    private fun createMenuButtons() {
        menuButton = createMenuButton("Menu", Gravity.RIGHT)
        rulesButton = createMenuButton("Rules", Gravity.LEFT)
        settingsButton = createMenuButton("Settings", Gravity.RIGHT)

        rulesButton.setImageBitmap(
            assets.open("global/rules.png").use { BitmapFactory.decodeStream(it) }
        )
        settingsButton.setImageBitmap(
            assets.open("global/settings.png").use { BitmapFactory.decodeStream(it) }
        )

        rulesButton.setOnClickListener { gameMenu.openRules() }
        settingsButton.setOnClickListener { gameMenu.openSettings() }
    }

    private fun createMenuButton(name: String, side: Int): ImageButton {
        val density = resources.displayMetrics.density
        val size = (48 * density).roundToInt()
        val margin = (8 * density).roundToInt()

        val button = ImageButton(this).apply {
            contentDescription = name
            background = null
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        rootFrame.addView(
            button,
            FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or side).apply {
                setMargins(margin, 0, margin, margin)
            },
        )
        return button
    }

    /** Portrait uses the burger menu. Landscape has room for the rules and settings buttons. */
    private fun layoutHud(width: Int, height: Int) {
        val density = resources.displayMetrics.density
        val isLandscape = width > height
        val sideWidth = min(94 * density, height * 0.265f)
        val headerHeight = min(112 * density, height * (if (isLandscape) 0.275f else 0.20f))

        menuButton.visibility = if (isLandscape) View.GONE else View.VISIBLE

        for (button in listOf(rulesButton, settingsButton)) {
            button.visibility = if (isLandscape) View.VISIBLE else View.GONE

            val params = button.layoutParams as FrameLayout.LayoutParams
            val size = max(48 * density, min(60 * density, height * 0.135f)).roundToInt()
            val margin = ((sideWidth - size) / 2).roundToInt().coerceAtLeast(0)
            params.width = size
            params.height = size
            params.setMargins(margin, 0, margin, margin)
            button.layoutParams = params
        }

        val unit = min(headerHeight / 100, width / 335f)

        for (view in listOf(myAvatarAnchor, opponentAvatarAnchor, youLabel)) {
            val isLabel = view === youLabel
            val params = view.layoutParams as FrameLayout.LayoutParams
            params.width = (64 * unit).roundToInt()
            params.height = ((if (isLabel) 18 else 44) * unit).roundToInt()
            params.topMargin = ((if (isLabel) 1 else 44) * unit).roundToInt()
            params.leftMargin = if (isLandscape) {
                ((sideWidth - params.width) / 2).roundToInt()
            } else {
                (13 * unit).roundToInt()
            }
            params.rightMargin = params.leftMargin

            if (view === myAvatarAnchor) {
                renderer.tallyAnchor.set(
                    params.leftMargin + params.width / 2f,
                    (params.topMargin + params.height).toFloat(),
                )
            }
            view.layoutParams = params
        }

        youLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12 * unit)
    }

    private fun setupGameMenu() {
        gameMenu = GameMenuController(
            activity = this,
            rootFrame = rootFrame,
            gameId = GAME_ID,
            rulesTitle = "Cornhole",
            rulesSections = rulesSections(),
            musicAssetPath = MUSIC_PATH,
            placement = GameMenuPlacement.BOTTOM_END,
            existingButton = menuButton,
            onDarkModeChanged = { renderer.darkMode = it },
        )
        gameMenu.preloadSounds(HIT_SFX_PATH, RAIL_SFX_PATH)

        addStylePicker(
            title = "Your bags",
            key = CornholeRules.BAG_COLOR_KEY,
            labels = CornholeRules.BAG_COLORS,
            drawPreview = { scene, canvas, width, height, style ->
                scene.drawBagPreview(canvas, width, height, style)
            },
            onSelected = renderer::setBagColor,
        )
        addStylePicker(
            title = "Board",
            key = CornholeRules.BOARD_STYLE_KEY,
            labels = CornholeRules.BOARD_STYLES,
            drawPreview = { scene, canvas, width, height, style ->
                scene.drawBoardPreview(canvas, width, height, style)
            },
            onSelected = renderer::setBoardStyle,
        )

        gameMenu.sheet.attachGameAvatar(myAvatarAnchor)
        gameMenu.sheet.attachOpponentAvatar(opponentAvatarAnchor)

        avatarWinBurstController = AvatarWinBurstController(
            root = rootFrame,
            localAnchor = myAvatarAnchor,
            opponentAnchor = opponentAvatarAnchor,
        )
    }

    private fun addStylePicker(
        title: String,
        key: String,
        labels: List<String>,
        drawPreview: (CornholeScene, Canvas, Float, Float, Int) -> Unit,
        onSelected: (Int) -> Unit,
    ) {
        val items = labels.mapIndexed { style, label ->
            SettingsSheet.PickerItem(
                id = style.toString(),
                label = label,
                preview = SettingsSheet.PickerPreview.Custom { context ->
                    object : View(context) {
                        private val scene = CornholeScene()

                        override fun onDraw(canvas: Canvas) {
                            drawPreview(scene, canvas, width.toFloat(), height.toFloat(), style)
                        }
                    }
                },
            )
        }

        gameMenu.sheet.addPickerSetting(title, "", SettingScope.Game(GAME_ID), key, items, "0") { id ->
            onSelected(id.toIntOrNull()?.takeIf { it in labels.indices } ?: 0)
        }
    }

    private fun rulesSections(): List<RulesPopup.Section> {
        return listOf(
            RulesPopup.Section(
                "Pitch a bag",
                "Flick up to lob a bag. Faster throws carry farther and slide more. Angle your flick to slide sideways, knock a bag off the board or push it into the hole.",
            ),
            RulesPopup.Section(
                "Four bags each",
                "Alternate pitches. A bag on the board is worth one point and a bag through the hole is worth three. Only the final positions count.",
            ),
            RulesPopup.Section(
                "First to 21",
                "Subtract the lower round total from the higher one. Only the difference scores. The scorer opens the next round, or the previous opener on a tie.",
            ),
            RulesPopup.Section(
                "Aim assist",
                "If you trail after a round, close misses get a small sideways nudge. It grows with the score gap and stops when you catch up. You control the power.",
            ),
        )
    }

    private fun setupTurnRecoveryOverlay() {
        turnRecoveryOverlay = attachTurnRecoveryOverlay(rootFrame) { retryPendingSend() }
    }

    private fun startGameSession() {
        val activityRef = WeakReference(this)

        gameSessionIPC = GameSessionIPC(applicationContext) { service ->
            val activity = activityRef.get() ?: return@GameSessionIPC
            if (!activity.isActive) return@GameSessionIPC

            val id = activity.sessionId
            activity.senderId = service.getSenderUUID(id)
            service.setSuppressNotifications(id, true)
            service.onMessageUpdated(id) { message ->
                activityRef.get()?.runOnUiThread { activityRef.get()?.handleMessage(message) }
            }
            activity.handleMessage(service.getCurrentMessage(id))
        }
    }

    private fun handleMessage(message: Map<String, String>) {
        if (!isActive) return

        val state = CornholeRules.readMessage(message)
        if (state == null || senderId.isBlank()) {
            if (turnState == null) {
                showBoard(null, "Open the latest game")
            }
            return
        }
        if ((message["num"]?.toIntOrNull() ?: 0) <= messageNumber) return

        val sequence = ++turnSequence
        sendAttempt++
        currentMessage = message
        turnState = state
        myPlayer = when {
            message["player2"] == senderId -> 2
            message["player1"] == senderId || messageNumber == 1 -> 1
            else -> 0
        }

        updateAvatars(message)
        turnRecoveryOverlay.hideRetry()

        val recovery = gameSessionIPC.getTurnRecovery(sessionId)
        val isMyTurn = canPlay(state)

        val savedBags = recovery?.takeIf { isMyTurn }?.let {
            if (it.sendAttempted) it.pendingUpdates else it.progress
        }
        renderer.loadBagColors(message, savedBags)

        if (recovery?.sendAttempted == true && isMyTurn) {
            showBoard(state, "")
            turnRecoveryOverlay.showRetry()
            return
        }

        val savedMoves = if (isMyTurn) recovery?.progress?.get(PROGRESS_KEY).orEmpty() else ""
        startTurn(state, message, savedMoves, sequence)
    }

    private fun updateAvatars(message: Map<String, String>) {
        val isSpectating = myPlayer == 0
        youLabel.visibility = if (isSpectating) View.INVISIBLE else View.VISIBLE
        gameMenu.sheet.setGameAvatarRefreshEnabled(!isSpectating)

        if (isSpectating) {
            val avatar = myAvatarAnchor.getChildAt(0) as? AvatarView
            avatar?.applyFromOpponentString(message["avatar1"].orEmpty())
        }
        message["avatar${3 - leftPlayer}"]?.let {
            gameMenu.sheet.applyOpponentAvatarString(it)
        }
    }

    private fun canPlay(state: CornholeState): Boolean {
        return state.nextPlayer == myPlayer && !state.isFinished
    }

    /** Picks up a half-finished turn, or replays the opponent's, before handing over the board. */
    private fun startTurn(
        state: CornholeState,
        message: Map<String, String>,
        savedMoves: String,
        sequence: Int,
    ) {
        hideStateLabel()
        turnMoves = ""
        localState = null

        val recovered = CornholeRules.simulateTurn(state, savedMoves)?.lastOrNull()
        if (recovered != null) {
            turnMoves = savedMoves
            renderer.play(recovered, myPlayer) {
                if (sequence == turnSequence && isActive) {
                    finishThrow(recovered.after)
                }
            }
            return
        }

        val before = CornholeRules.decodeState(message["replay"].orEmpty(), state.version)
        val shouldReplay = message["sender"] != senderId || state.isFinished
        val throws = if (before != null && shouldReplay) {
            CornholeRules.simulateTurn(before, message["move"].orEmpty()).orEmpty()
        } else {
            emptyList()
        }
        playReplay(throws, 0, state, sequence)
    }

    private fun playReplay(
        throws: List<CornholeThrow>,
        index: Int,
        state: CornholeState,
        sequence: Int,
    ) {
        if (sequence != turnSequence || !isActive) return

        if (index >= throws.size) {
            showConfirmedState(state)
            return
        }
        renderer.play(throws[index], leftPlayer) {
            playReplay(throws, index + 1, state, sequence)
        }
    }

    private fun showConfirmedState(state: CornholeState) {
        localState = state
        renderer.show(state, leftPlayer, canPlay(state))

        when {
            state.isFinished -> showGameOverLabel(state)
            myPlayer == 0 -> showStateLabel("Spectating")
            !canPlay(state) -> showStateLabel(TEXT_WAITING_FULL, dimmed = true)
            else -> hideStateLabel()
        }
    }

    private fun handleThrow(move: String) {
        val state = localState ?: return
        val start = turnState ?: return
        if (!canPlay(state)) return

        val result = CornholeRules.simulateWithAssist(state, move)
        if (result == null) {
            showConfirmedState(state)
            return
        }

        val (sentMove, thrown) = result
        val moves = if (turnMoves.isEmpty()) sentMove else "$turnMoves;$sentMove"
        val progress = mapOf(
            PROGRESS_KEY to moves,
            "bag$myPlayer" to renderer.currentBagColor.toString(),
        )
        if (!gameSessionIPC.saveTurnProgress(sessionId, progress)) {
            showConfirmedState(state)
            return
        }

        turnMoves = moves
        val sequence = turnSequence
        renderer.play(thrown, myPlayer) {
            if (isActive && sequence == turnSequence) {
                finishThrow(thrown.after)
            }
        }
    }

    private fun finishThrow(state: CornholeState) {
        val start = turnState ?: return

        if (canPlay(state)) {
            showConfirmedState(state)
            return
        }

        val updates = CornholeRules.buildUpdates(
            before = start,
            after = state,
            moves = turnMoves,
            number = messageNumber,
            senderId = senderId,
            avatar = AvatarView.buildAvatarString(),
            bagColor = renderer.currentBagColor,
        )
        sendTurn(updates, isRetry = false)
    }

    private fun sendTurn(updates: Map<String, String>, isRetry: Boolean) {
        val start = turnState ?: return

        val latest = gameSessionIPC.getCurrentMessage(sessionId)
        if (latest["num"] != currentMessage["num"] || latest["id"] != currentMessage["id"]) {
            if (latest.isNotEmpty()) {
                handleMessage(latest)
            } else {
                turnRecoveryOverlay.showRetry()
            }
            return
        }

        val message = currentMessage + updates
        val state = CornholeRules.readMessage(message)
        if (state == null) {
            showConfirmedState(start)
            return
        }

        val attempt = ++sendAttempt
        turnRecoveryOverlay.hideRetry()
        showBoard(state, TEXT_SENT)

        val onSent: () -> Unit = {
            runOnUiThread {
                if (isActive && attempt == sendAttempt && turnState === start) {
                    handleSendConfirmed(state, message)
                }
            }
        }

        gameMenu.playGameSentPending()
        val dispatched = if (isRetry) {
            gameSessionIPC.retryPendingSend(sessionId, onSent)
        } else {
            gameSessionIPC.updateSession(updates, sessionId, onSent)
        }

        renderer.postDelayed({
            if (isActive && attempt == sendAttempt && turnState === start) {
                handleSendTimeout()
            }
        }, if (dispatched) SEND_TIMEOUT_MS else 0L)
    }

    private fun handleSendConfirmed(state: CornholeState, message: Map<String, String>) {
        sendAttempt++
        turnRecoveryOverlay.hideRetry()
        turnState = state
        currentMessage = message

        val sequence = ++turnSequence
        gameMenu.playGameSentConfirmed()
        showBoard(state, TEXT_SENT_CHECK)
        renderer.postDelayed({
            if (isActive && sequence == turnSequence) {
                showConfirmedState(state)
            }
        }, 700)
    }

    private fun handleSendTimeout() {
        val latest = gameSessionIPC.getCurrentMessage(sessionId)
        if ((latest["num"]?.toIntOrNull() ?: 0) > messageNumber) {
            handleMessage(latest)
        } else {
            turnRecoveryOverlay.showRetry()
        }
    }

    private fun retryPendingSend() {
        val recovery = gameSessionIPC.getTurnRecovery(sessionId)
        val updates = recovery?.pendingUpdates
        if (!updates.isNullOrEmpty()) {
            sendTurn(updates, isRetry = true)
            return
        }

        turnRecoveryOverlay.hideRetry()
        val latest = gameSessionIPC.getCurrentMessage(sessionId)
        if (latest.isEmpty()) {
            turnRecoveryOverlay.showRetry()
        } else if (latest["num"] != currentMessage["num"]) {
            handleMessage(latest)
        } else {
            turnState?.let {
                startTurn(it, currentMessage, recovery?.progress?.get(PROGRESS_KEY) ?: turnMoves, ++turnSequence)
            }
        }
    }

    private fun showBoard(state: CornholeState?, text: String) {
        renderer.show(state ?: CornholeState(), leftPlayer, false)
        showStateLabel(text)
    }

    private fun showGameOverLabel(state: CornholeState) {
        val outcome = state.score(leftPlayer).compareTo(state.score(3 - leftPlayer))
        val isSpectating = myPlayer == 0

        val text = when {
            outcome == 0 -> "Draw!"
            isSpectating -> if (outcome > 0) "Player 1 Wins!" else "Player 2 Wins!"
            outcome > 0 -> "You Win!"
            else -> "You Lose!"
        }
        val color = when {
            outcome == 0 -> Color.WHITE
            isSpectating || outcome > 0 -> Color.rgb(255, 214, 0)
            else -> Color.rgb(255, 51, 51)
        }

        showStateLabel(text, dimmed = true, color = color)
        avatarWinBurstController.show(outcome, statusDimView, stateLabel)
    }

    private fun showStateLabel(text: String, dimmed: Boolean = false, color: Int = Color.WHITE) {
        stateLabel.removeCallbacks(waitingDotsRunnable)
        stateLabel.animate().cancel()
        stateLabel.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        statusDimView.visibility = if (dimmed) View.VISIBLE else View.GONE

        stateLabel.setTextColor(color)
        stateLabel.text = if (text == TEXT_SENT_CHECK) purpleCheckText() else text

        // Leaves room for the check so the label doesn't jump when it appears.
        val widestText = if (text == TEXT_SENT) TEXT_SENT_CHECK else text
        val textWidth = ceil(stateLabel.paint.measureText(widestText)).toInt()
        stateLabel.layoutParams = stateLabel.layoutParams.apply {
            width = textWidth + stateLabel.paddingLeft + stateLabel.paddingRight + 2
        }

        if (text == TEXT_WAITING_FULL) {
            waitingDots = 1
            waitingDotsRunnable.run()
        }

        stateLabel.alpha = if (dimmed) 0f else 1f
        if (dimmed) {
            stateLabel.animate().alpha(1f).setDuration(220).start()
        }
    }

    private fun hideStateLabel() {
        showStateLabel("")
    }

    private fun purpleCheckText(): SpannableString {
        return SpannableString(TEXT_SENT_CHECK).apply {
            setSpan(
                ForegroundColorSpan(0xFF7257D8.toInt()),
                TEXT_SENT_CHECK.length - 1,
                TEXT_SENT_CHECK.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }

    private fun playImpactSound(isRail: Boolean, strength: Float) {
        if (!hasWindowFocus()) return

        gameMenu.playSound(
            if (isRail) RAIL_SFX_PATH else HIT_SFX_PATH,
            strength * 0.9f,
            0.94f + strength * 0.12f,
        )
    }

    override fun onResume() {
        super.onResume()
        gameMenu.onResume()
        gameSessionIPC.setSuppressNotifications(sessionId, true)
    }

    override fun onPause() {
        gameMenu.onPause()
        gameSessionIPC.setSuppressNotifications(sessionId, false)
        super.onPause()
    }

    override fun onDestroy() {
        stateLabel.removeCallbacks(waitingDotsRunnable)
        turnRecoveryOverlay.destroy()
        renderer.stop()
        avatarWinBurstController.destroy()
        gameMenu.destroy()
        gameSessionIPC.releaseSession(sessionId)
        gameSessionIPC.disconnect()
        super.onDestroy()
    }

    companion object {
        private const val GAME_ID = "cornhole"
        private const val PROGRESS_KEY = "roll"
        private const val SEND_TIMEOUT_MS = 8500L

        private const val MUSIC_PATH = "bocce/bocce.wav"
        private const val HIT_SFX_PATH = "bocce/ball.wav"
        private const val RAIL_SFX_PATH = "bocce/rail.wav"

        private const val TEXT_SENT = "Sent"
        private const val TEXT_SENT_CHECK = "Sent ✔"
        private const val TEXT_WAITING_BASE = "WAITING FOR OPPONENT"
        private const val TEXT_WAITING_FULL = "$TEXT_WAITING_BASE..."
    }
}
