package com.openbubbles.openpigeon

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.color.ColorProvider as DayNight
import com.bluebubbles.messaging.IKeyboardHandle
import com.bluebubbles.messaging.IMadridExtension
import com.bluebubbles.messaging.IMessageViewHandle
import com.bluebubbles.messaging.IViewUpdateCallback
import com.bluebubbles.messaging.MadridMessage
import com.openbubbles.openpigeon.MadridExtension.Companion.games
import com.openbubbles.openpigeon.anagrams.AnagramsGame
import com.openbubbles.openpigeon.archery.ArcheryGame
import com.openbubbles.openpigeon.basketball.BasketballGame
import com.openbubbles.openpigeon.battleship.BattleshipGame
import com.openbubbles.openpigeon.checkers.CheckersGame
import com.openbubbles.openpigeon.chess.ChessGame
import com.openbubbles.openpigeon.connect.ConnectGame
import com.openbubbles.openpigeon.crazy8.Crazy8Game
import com.openbubbles.openpigeon.darts.DartsGame
import com.openbubbles.openpigeon.dots.DotsGame
import com.openbubbles.openpigeon.fill.FillerGame
import com.openbubbles.openpigeon.golf.GolfGame
import com.openbubbles.openpigeon.gomoku.GomokuGame
import com.openbubbles.openpigeon.knockout.KnockoutGame
import com.openbubbles.openpigeon.mancala.MancalaGame
import com.openbubbles.openpigeon.paintball.PaintGame
import com.openbubbles.openpigeon.pong.PongGame
import com.openbubbles.openpigeon.pool.NineBallGame
import com.openbubbles.openpigeon.pool.PoolGame
import com.openbubbles.openpigeon.questions.QuestionsGame
import com.openbubbles.openpigeon.reversi.ReversiGame
import com.openbubbles.openpigeon.settings.AvatarSettingsActivity
import com.openbubbles.openpigeon.shuffle.ShuffleGame
import com.openbubbles.openpigeon.tanks.TanksGame
import com.openbubbles.openpigeon.util.OpenPigeonLog
import com.openbubbles.openpigeon.wordbites.WordbitesGame
import com.openbubbles.openpigeon.wordgames.WordGames
import com.openbubbles.openpigeon.wordhunt.WordHuntGame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

private const val KEYBOARD_DEFAULT_HEIGHT_DP = 300
private const val KEYBOARD_EXPANDED_HEIGHT_DP = 380
private const val GAME_PICKER_HEADER_HEIGHT_DP = 44
private const val GAME_PICKER_MAX_ROW_HEIGHT_DP = 100
private const val GAME_PICKER_MIN_ROW_HEIGHT_DP = 80
private const val GAME_PICKER_MIN_ROWS = 2
private const val GAME_PICKER_MAX_ROWS = 4
private const val GAME_PICKER_MAX_POSTER_HEIGHT_DP = 74
// Column padding (2dp), recent-row divider (1dp) and a little slack for rounding.
private const val GAME_PICKER_VERTICAL_CHROME_DP = 5
private const val GAME_PICKER_FALLBACK_NAV_BAR_DP = 48
// Row bottom padding (2dp) + game cell padding (2dp).
private const val GAME_PICKER_ROW_CHROME_DP = 4
private const val GAME_PICKER_LABEL_HEIGHT_DP = 14

data class GamePickerLayout(val rows: Int, val rowHeightDp: Int, val posterHeightDp: Int)
private const val EXPANDED_OPENBUBBLES_MAJOR = 2


class MadridExtension(val context: Context) : IMadridExtension.Stub() {
    init { OpenPigeonLog.installContext(context) }

    companion object {
        var currentKeyboardHandle: IKeyboardHandle? = null

        val activeSessions: MutableMap<String, GameSession> = mutableMapOf()

        val games: List<Game> = listOf(
            PoolGame(),
            BattleshipGame(),
            BasketballGame(),
            ArcheryGame(),
            WordGames(),
            DartsGame(),
            PongGame(),
            GolfGame(),
            KnockoutGame(),
            Crazy8Game(),
            ConnectGame(),
            PaintGame(),
            ShuffleGame(),
            TanksGame(),
            FillerGame(),
            CheckersGame(),
            ChessGame(),
            MancalaGame(),
            DotsGame(),
            GomokuGame(),
            ReversiGame(),
            NineBallGame(),
            QuestionsGame(),
            WordHuntGame(), //Marked Hidden as inside Word Games Wrapper
            AnagramsGame(), //Marked Hidden as inside Word Games Wrapper
            WordbitesGame() //Marked Hidden as inside Word Games Wrapper
        )

        fun getSessionFor(id: String, handle: IMessageViewHandle): GameSession {
            return activeSessions.getOrPut(id) {
                GameSession(handle)
            }
        }

        fun noteRecentGame(context: Context, name: String) = context.getSharedPreferences("openpigeon", Context.MODE_PRIVATE).run {
            edit { putString("recent_games", (listOf(name) + getString("recent_games", "").orEmpty().split(",")).filter { it.isNotBlank() }.distinct().take(5).joinToString(",")) }
        }

        fun findByName(name: String): Game? {
            return when (name) {
                "pool3" -> games.find { it.getName() == "pool" }
                "pool2" -> games.find { it.getName() == "pool2" }
                else -> games.find { it.getName() == name }
            }
        }

        var currentUserCount: Int = 2
    }

    @Volatile
    private var callback: IViewUpdateCallback? = null

    override fun keyboardClosed() {
        currentKeyboardHandle = null
        callback = null
        configuringGame = null
    }

    var configuringGame: Game? = null
    var currentPage: Int = 0
    var showingTutorial: Boolean = false
    @Volatile
    var tutorialStep: Int = 0

    /** Drives the checkmark on the battery optimization step. */
    @Volatile
    var batteryStepChecked: Boolean = false
    private val tutorialScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var batteryCheckJob: Job? = null

    fun goToTutorialStep(step: Int) {
        BatteryOptimization.setStepPending(context, false)
        batteryStepChecked = false
        tutorialStep = step
        updateKeyboard()
        if (step == BATTERY_TUTORIAL_STEP) checkBatteryStep()
    }

    /** Ticks the battery step once optimization is off, then moves on after a second. */
    @Synchronized
    fun checkBatteryStep() {
        batteryCheckJob?.cancel()
        batteryCheckJob = tutorialScope.launch {
            // Settings can apply the change slightly after the user leaves the page.
            for (attempt in 0 until 6) {
                if (BatteryOptimization.isDisabled(context)) break
                delay(300)
            }
            if (!BatteryOptimization.isDisabled(context) || !isBatteryStepOpen()) return@launch

            batteryStepChecked = true
            updateKeyboard()
            delay(1000)

            if (isBatteryStepOpen()) goToTutorialStep(BATTERY_TUTORIAL_STEP + 1)
        }
    }

    // With the keyboard closed, the pending flag makes keyboardOpened() resume the check instead.
    private fun isBatteryStepOpen() =
        callback != null && showingTutorial && tutorialStep == BATTERY_TUTORIAL_STEP
    var keyboardHeightDp: Int = KEYBOARD_DEFAULT_HEIGHT_DP

    private var lastHostPackageLog: String = ""

    private fun updateKeyboardHeightForHost() {
        val uid = getCallingUid()
        val pm = context.packageManager
        val packages = pm.getPackagesForUid(uid)?.toList().orEmpty()

        keyboardHeightDp = KEYBOARD_DEFAULT_HEIGHT_DP

        val details = packages.map { pkg ->
            val label = runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault("")

            val version = runCatching {
                pm.getPackageInfo(pkg, 0).versionName ?: ""
            }.getOrDefault("")

            val hostName = "$pkg $label".lowercase()
            val isOpenBubblesHost =
                hostName.contains("openbubbles") || hostName.contains("bluebubbles")

            val major = Regex("\\d+").find(version)?.value?.toIntOrNull() ?: 0
            val expanded =
                isOpenBubblesHost &&
                        major >= EXPANDED_OPENBUBBLES_MAJOR &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

            if (expanded) {
                keyboardHeightDp = KEYBOARD_EXPANDED_HEIGHT_DP
            }

            "$pkg label=$label version=$version host=$isOpenBubblesHost expanded=$expanded"
        }

        val logLine = "uid=$uid height=$keyboardHeightDp rows=${gamePickerRowsPerPage()} packages=${details.joinToString("; ")}"
        if (logLine != lastHostPackageLog) {
            lastHostPackageLog = logLine
            OpenPigeonLog.i("MadridExtension", "keyboard host: $logLine")
        }
    }

    fun gamePickerRowsPerPage(): Int = gamePickerLayout().rows

    private fun navigationBarHeightDp(): Int {
        val res = context.resources
        @SuppressLint("DiscouragedApi", "InternalInsetResource")
        val id = res.getIdentifier("navigation_bar_height", "dimen", "android")
        val px = if (id > 0) runCatching { res.getDimensionPixelSize(id) }.getOrDefault(0) else 0
        return if (px > 0) ceil(px / res.displayMetrics.density).toInt() else GAME_PICKER_FALLBACK_NAV_BAR_DP
    }

    /**
     * Packs as many rows as fit in the space below the header, then grows each row (and its
     * poster) to share the leftover height so there is little dead space above or below.
     * Falls back to [GAME_PICKER_MIN_ROWS] if the space is smaller than expected.
     */
    fun gamePickerLayout(): GamePickerLayout {
        // The system navigation bar overlaps the bottom of the host's keyboard area,
        // so rows that would sit under it are cut off. Leave that strip empty.
        val available = (keyboardHeightDp - GAME_PICKER_HEADER_HEIGHT_DP - GAME_PICKER_VERTICAL_CHROME_DP - navigationBarHeightDp())
            .coerceAtLeast(GAME_PICKER_MIN_ROWS * GAME_PICKER_MIN_ROW_HEIGHT_DP)
        val rows = (available / GAME_PICKER_MIN_ROW_HEIGHT_DP).coerceIn(GAME_PICKER_MIN_ROWS, GAME_PICKER_MAX_ROWS)
        val rowHeight = (available / rows).coerceIn(GAME_PICKER_MIN_ROW_HEIGHT_DP, GAME_PICKER_MAX_ROW_HEIGHT_DP)
        val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
        val labelHeight = ceil(GAME_PICKER_LABEL_HEIGHT_DP * fontScale).toInt()
        val poster = (rowHeight - GAME_PICKER_ROW_CHROME_DP - labelHeight).coerceIn(48, GAME_PICKER_MAX_POSTER_HEIGHT_DP)
        return GamePickerLayout(rows, rowHeight, poster)
    }

    @Composable
    fun MainKeyboard() {
        if (showingTutorial) {
            RenderKeyboardTutorial(this@MadridExtension)
        } else if (configuringGame != null) {
            RenderKeyboardConfig(this@MadridExtension, configuringGame!!)
        } else {
            RenderKeyboard(this@MadridExtension)
        }
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    fun updateKeyboard() {
        val cb = callback ?: return

        val displayMetrics = context.resources.displayMetrics
        val dpWidth = displayMetrics.widthPixels / displayMetrics.density

        val result = runBlocking {
            keyboardRemoteViews.compose(context, DpSize(dpWidth.dp, keyboardHeightDp.dp)) {
                MainKeyboard()
            }
        }

        val mainHandler = Handler(Looper.getMainLooper())

        mainHandler.post {
            try {
                cb.updateView(result.remoteViews)
            } catch (t: Throwable) {
                OpenPigeonLog.e("MadridExtension", "updateKeyboard updateView failed", t)
            }
        }

    }
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    val keyboardRemoteViews = GlanceRemoteViews()
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    override fun keyboardOpened(callback: IViewUpdateCallback?, handle: IKeyboardHandle?, userCount: Int): RemoteViews {
        this.callback = callback

        val displayMetrics = context.resources.displayMetrics
        val dpWidth = displayMetrics.widthPixels / displayMetrics.density
        updateKeyboardHeightForHost()

        com.openbubbles.openpigeon.settings.GameStats.init(context)
        currentUserCount = userCount
        val sharedPrefs = context.getSharedPreferences("openpigeon", Context.MODE_PRIVATE)
        showingTutorial = !sharedPrefs.getBoolean("tutorial_seen", false)
        if (showingTutorial) {
            // Opening Settings can close the keyboard; come back to the battery step, not the start.
            val resumeBatteryStep = BatteryOptimization.isStepPending(context)
            tutorialStep = if (resumeBatteryStep) BATTERY_TUTORIAL_STEP else 0
            batteryStepChecked = resumeBatteryStep && BatteryOptimization.isDisabled(context)
            if (resumeBatteryStep) checkBatteryStep()
        }
        val result = runBlocking {
            keyboardRemoteViews.compose(context, DpSize(dpWidth.dp, keyboardHeightDp.dp)) {
                MainKeyboard()
            }
        }

        currentKeyboardHandle = handle

        return result.remoteViews
    }

    override fun didTapTemplate(message: MadridMessage?, handle: IMessageViewHandle?, userCount: Int) {
        if (message == null || handle == null) return
        OpenPigeonLog.i("OPDiag", "HOST->didTapTemplate session=${message.session} handle=${handle.asBinder().hashCode()}")
        val session = getSessionFor(message.session, handle)
        session.handleNewMessage(message)
        session.updateHandle(handle, message)
        val game = session.getGame()

        OpenPigeonLog.i("Session", message.session.toString())
        if (game != null ) {
            noteRecentGame(context, game.getName())
            val intent = Intent(context, game.gameClass())
                .apply {
                    putExtra("SESSION", message.session)
                    putExtra("GAME", session.getGame()?.getName())
                    putExtra("DISPLAY_GAME", session.currentMessage["game_name"])
                    data = "data://${message.session}/${System.currentTimeMillis()}".toUri()
                }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(intent)
        } else {
            OpenPigeonLog.e("Game","null")
            return
        }
    }


    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    override fun getLiveView(
        callback: IViewUpdateCallback?,
        message: MadridMessage?,
        handle: IMessageViewHandle?,
        userCount: Int
    ): RemoteViews {
        val session = getSessionFor(message!!.session, handle!!)
        OpenPigeonLog.i("OPDiag", "HOST->getLiveView session=${message.session} handle=${handle.asBinder().hashCode()} guid=${message.messageGuid}")
        session.handleNewMessage(message)
        session.updateHandle(handle, message)

        val displayMetrics = context.resources.displayMetrics
        val dpWidth = displayMetrics.widthPixels / displayMetrics.density
        val messageWidth = ((dpWidth * 0.60f).roundToInt() - 10)
            .coerceAtLeast(1)

        val messageHeight = 250

        val result = runBlocking {
            session.liveRemoteViews.compose(
                context,
                DpSize(messageWidth.dp, messageHeight.dp)
            ) {
                RenderLiveExtension(
                    extension = this@MadridExtension,
                    session = session,
                    message = message,
                    previewWidthDp = messageWidth,
                    previewHeightDp = messageHeight
                )
            }
        }

        return result.remoteViews
    }

    override fun messageUpdated(message: MadridMessage?) {
        OpenPigeonLog.i("OPDiag", "HOST->messageUpdated session=${message?.session} known=${message?.session?.let { activeSessions.containsKey(it) }} guid=${message?.messageGuid}")
        if (message == null) return
        try { activeSessions[message.session]?.handleNewMessage(message) } catch (t: Throwable) { OpenPigeonLog.e("OPDiag", "messageUpdated threw", t) }
        OpenPigeonLog.i("update", "message")
    }

}

class ChooseGameCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val game = parameters[gameName]?.let { MadridExtension.findByName(it) } ?: return

        if (game.isConfigurable()) {
            MadridExtensionService.extension?.let {
                it.configuringGame = game
                it.updateKeyboard()
            }
        }

        if (MadridExtension.currentUserCount < game.minPlayerRequirement()) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, "Minimum ${game.minPlayerRequirement()} players required for this game!", Toast.LENGTH_LONG).show()
            }
            return
        }

        val message = game.buildGameMessage(context, game.getNewGameData(context) ?: return, null)

        MadridExtension.currentKeyboardHandle?.addMessage(message)
        MadridExtension.noteRecentGame(context, game.getName())
    }
}

class GoBackCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        MadridExtensionService.extension?.let {
            it.configuringGame = null
            it.updateKeyboard()
        }
    }
}

@Composable
fun RenderKeyboardGame(
    game: Game,
    extension: MadridExtension?,
    modifier: GlanceModifier = GlanceModifier,
    rowHeightDp: Int = GAME_PICKER_MAX_ROW_HEIGHT_DP,
    posterHeightDp: Int = GAME_PICKER_MAX_POSTER_HEIGHT_DP,
) {
    val wins = extension?.let {
        com.openbubbles.openpigeon.settings.GameStats.init(it.context)
        com.openbubbles.openpigeon.settings.GameStats.getWins(game.getName())
    } ?: 0

    Column(
        modifier = modifier.height(rowHeightDp.dp).padding(1.dp),
        horizontalAlignment = Alignment.Horizontal.CenterHorizontally
    ) {
        Box(
            modifier = GlanceModifier.wrapContentHeight(),
            contentAlignment = Alignment.TopEnd
        ) {
            Image(
                ImageProvider(game.gamePoster(null)),
                contentDescription = game.displayName(),
                modifier = GlanceModifier.wrapContentHeight().clickable(
                    onClick = actionRunCallback<ChooseGameCallback>(actionParametersOf(
                        gameName to game.getName()
                    ))
                ).height(posterHeightDp.dp).cornerRadius(5.dp),
                contentScale = ContentScale.Crop,
            )
            if (wins > 0) {
                Row(
                    modifier = GlanceModifier
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .cornerRadius(4.dp)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.Vertical.CenterVertically
                ) {
                    Image(
                        ImageProvider(R.drawable.crown_24px),
                        "Wins",
                        modifier = GlanceModifier.width(12.dp).height(12.dp)
                    )
                    Spacer(modifier = GlanceModifier.width(2.dp))
                    Text(
                        wins.toString(),
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = fixedColor(Color.White)
                        )
                    )
                }
            }
        }
        Text(game.displayName().uppercase(),
            style = TextStyle(
                color = KEYBOARD_SECONDARY_TEXT_COLOR,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp
            )
        )
    }
}

private val page = ActionParameters.Key<Int>("page")
class ChangePageCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        MadridExtensionService.extension?.let {
            it.currentPage = parameters[page]!!
            it.updateKeyboard()
        }
    }
}

class DismissTutorialCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val sharedPrefs = context.getSharedPreferences("openpigeon", Context.MODE_PRIVATE)
        sharedPrefs.edit { putBoolean("tutorial_seen", true) }
        BatteryOptimization.setStepPending(context, false)

        MadridExtensionService.extension?.let {
            it.showingTutorial = false
            it.updateKeyboard()
        }
    }
}

class DismissCrashCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        OpenPigeonLog.clearPendingCrash(context)
        MadridExtensionService.extension?.updateKeyboard()
    }
}

class NextTutorialStepCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        MadridExtensionService.extension?.let {
            it.goToTutorialStep(it.tutorialStep + 1)
        }
    }
}

private data class TutorialStep(val title: String, val body: String)

private const val BATTERY_TUTORIAL_TITLE = "Keep OpenPigeon running"

private val tutorialSteps = listOf(
    TutorialStep(
        "Welcome to OpenPigeon!",
        "Tap any game below to start playing with your friends. Use the arrows at the top to see more games."
    ),
    TutorialStep(
        "Make it yours",
        "Tap Settings in the top bar to customize your avatar. It shows up in every game."
    ),
    TutorialStep(
        "Track your stats",
        "Tap About, then Options, then Stats to see your wins, streaks and record against each opponent."
    ),
    TutorialStep(
        "Quick access",
        "Turn on Recent Games in About, then Options, to keep your last 5 games in the first row."
    ),
    TutorialStep(
        BATTERY_TUTORIAL_TITLE,
        "Battery optimization can stop OpenPigeon from responding. " +
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Tap Disable, open Battery, then choose Unrestricted."
            else "Tap Disable, show all apps, then set OpenPigeon to Don't optimize."
    ),
    TutorialStep(
        "Feedback welcome",
        "Find a bug or have an idea? Reach us on Discord or GitHub. We'd love to hear from you!"
    )
)

private val BATTERY_TUTORIAL_STEP = tutorialSteps.indexOfFirst { it.title == BATTERY_TUTORIAL_TITLE }

@Composable
fun RenderKeyboardTutorial(extension: MadridExtension?) {
    val step = (extension?.tutorialStep ?: 0).coerceIn(0, tutorialSteps.size - 1)
    val isLastStep = step == tutorialSteps.size - 1
    val isBatteryStep = step == BATTERY_TUTORIAL_STEP
    val batteryChecked = isBatteryStep && extension?.batteryStepChecked == true
    val current = tutorialSteps[step]

    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(DayNight(day = Color.White, night = Color.Transparent))
            .padding(16.dp),
        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Image(
            ImageProvider(R.drawable.madrid_icon),
            "OpenPigeon",
            modifier = GlanceModifier.width(60.dp).height(60.dp).padding(bottom = 8.dp)
        )
        Row(
            modifier = GlanceModifier.padding(bottom = 8.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            if (isBatteryStep) {
                Image(
                    ImageProvider(if (batteryChecked) R.drawable.tutorial_check_done else R.drawable.tutorial_check_empty),
                    if (batteryChecked) "Battery optimization disabled" else "Battery optimization still on",
                    modifier = GlanceModifier.width(24.dp).height(24.dp)
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
            }
            Text(
                current.title,
                style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = KEYBOARD_TEXT_COLOR, textAlign = TextAlign.Center)
            )
        }
        Text(
            current.body,
            style = TextStyle(fontSize = 14.sp,
                color = KEYBOARD_SECONDARY_TEXT_COLOR, textAlign = TextAlign.Center),
            modifier = GlanceModifier.padding(horizontal = 24.dp, vertical = 12.dp)
        )

        Row(modifier = GlanceModifier.padding(bottom = 12.dp)) {
            for (i in tutorialSteps.indices) {
                Box(
                    modifier = GlanceModifier
                        .width(8.dp)
                        .height(8.dp)
                        .cornerRadius(4.dp)
                        .background(
                            if (i == step) DayNight(day = Color(0xFF3A3A3C), night = Color.LightGray)
                            else DayNight(day = Color(0xFFD1D1D6), night = Color.DarkGray)
                        )
                ) { }

                if (i < tutorialSteps.size - 1) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                }
            }
        }

        Row(
            modifier = GlanceModifier.padding(top = 2.dp),
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            if (!isLastStep) {
                Text(
                    "Skip",
                    style = TextStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = DayNight(day = Color(0xFF3C3C43), night = Color.White),
                        textAlign = TextAlign.Center
                    ),
                    modifier = GlanceModifier
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .background(DayNight(day = Color(0xFFE5E5EA), night = Color.Gray))
                        .cornerRadius(8.dp)
                        .clickable(
                            // On the battery step Skip only skips that step, not the whole tutorial.
                            onClick =
                                if (isBatteryStep) actionRunCallback<NextTutorialStepCallback>()
                                else actionRunCallback<DismissTutorialCallback>()
                        )
                )

                Spacer(modifier = GlanceModifier.width(10.dp))
            }

            Text(
                when {
                    isLastStep -> "Got it"
                    isBatteryStep -> "Disable"
                    else -> "Next"
                },
                style = TextStyle(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = fixedColor(Color.White),
                    textAlign = TextAlign.Center
                ),
                modifier = GlanceModifier
                    .padding(horizontal = 24.dp, vertical = 10.dp)
                    .background(DayNight(day = Color(0xFF007AFF), night = Color.DarkGray))
                    .cornerRadius(8.dp)
                    .clickable(
                        onClick =
                            if (isLastStep) {
                                actionRunCallback<DismissTutorialCallback>()
                            } else if (isBatteryStep && extension != null) {
                                // CLEAR_TASK drops a Settings page left over from an earlier attempt.
                                actionStartActivity(
                                    Intent(extension.context, BatteryOptimizationActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                )
                            } else {
                                actionRunCallback<NextTutorialStepCallback>()
                            }
                    )
            )
        }
    }
}

@Composable
fun RenderKeyboard(extension: MadridExtension?) {
    val itemsPerRow = 5
    val pickerLayout = extension?.gamePickerLayout()
        ?: GamePickerLayout(GAME_PICKER_MIN_ROWS, GAME_PICKER_MAX_ROW_HEIGHT_DP, GAME_PICKER_MAX_POSTER_HEIGHT_DP)
    val rowsPerPage = pickerLayout.rows
    val itemsPerPage = itemsPerRow * rowsPerPage
    val hiddenGameNames = setOf("hunt", "anagrams", "wordbites")
    val visibleGames = games.filter { it.getName() !in hiddenGameNames }
    val prefs = extension?.context?.getSharedPreferences("openpigeon", Context.MODE_PRIVATE)
    val recent: List<Game?> = if (prefs?.getBoolean("show_recent_games", false) != true) emptyList()
        else prefs.getString("recent_games", "").orEmpty().split(",").mapNotNull { MadridExtension.findByName(it) }.take(itemsPerRow)
            .let { if (it.isEmpty()) it else it + List(itemsPerRow - it.size) { null } }
    val pickerGames = recent + visibleGames
    val totalPages = ceil(pickerGames.size / itemsPerPage.toDouble()).toInt().coerceAtLeast(1)
    val p = (extension?.currentPage ?: 0).coerceIn(0, totalPages - 1)

    val startIndex = min(itemsPerPage * p, pickerGames.size)
    val endIndex = min(itemsPerPage * (p + 1), pickerGames.size)
    val pageGames = pickerGames.subList(startIndex, endIndex)
    Column(modifier = GlanceModifier.fillMaxHeight().background(DayNight(day = Color.White, night = Color.Transparent)).padding(1.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.fillMaxWidth().height(GAME_PICKER_HEADER_HEIGHT_DP.dp)
        ) {
            val arrowSlotWidth = 38.dp

            Box(
                modifier = GlanceModifier.width(arrowSlotWidth).height(GAME_PICKER_HEADER_HEIGHT_DP.dp),
                contentAlignment = Alignment.Center
            ) {
                if (p > 0) {
                    Image(
                        ImageProvider(R.drawable.baseline_arrow_back_ios_24),
                        "Back",
                        modifier = GlanceModifier
                            .width(24.dp)
                            .height(24.dp)
                            .clickable(
                                actionRunCallback<ChangePageCallback>(
                                    actionParametersOf(page to (p - 1))
                                )
                            )
                    )
                }
            }

            Row(
                horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier.defaultWeight()
            ) {
                if (extension != null && OpenPigeonLog.pendingCrashTime(extension.context) != null) {
                    Text(
                        "⚠ Game crashed · Tap to send report",
                        style = TextStyle(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = KEYBOARD_TEXT_COLOR
                        ),
                        modifier = GlanceModifier.clickable(
                            actionStartActivity(
                                Intent(
                                    extension.context,
                                    AboutActivity::class.java
                                ).putExtra("crash_report", true)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        )
                    )
                    Text(
                        "✕", style = TextStyle(fontSize = 16.sp, color = KEYBOARD_TEXT_COLOR),
                        modifier = GlanceModifier.padding(start = 10.dp)
                            .clickable(actionRunCallback<DismissCrashCallback>())
                    )
                    return@Row
                }
                Image(
                    ImageProvider(R.drawable.madrid_icon),
                    "OpenPigeon",
                    modifier = GlanceModifier.width(42.dp).padding(5.dp).wrapContentHeight()
                )
                Text(
                    "Games",
                    style = TextStyle(fontSize = 21.sp, color = KEYBOARD_TEXT_COLOR),
                    modifier = GlanceModifier.padding(end = 5.dp)
                )
                Text("|", style = TextStyle(fontSize = 24.sp, color = KEYBOARD_SECONDARY_TEXT_COLOR))
                Text(
                    "Settings",
                    style = TextStyle(fontSize = 13.sp, color = KEYBOARD_TEXT_COLOR),
                    modifier = GlanceModifier.padding(start = 5.dp, end = 5.dp)
                        .clickable(onClick = actionStartActivity<AvatarSettingsActivity>())
                )
                Text("|", style = TextStyle(fontSize = 24.sp, color = KEYBOARD_SECONDARY_TEXT_COLOR))
                Text(
                    "About",
                    style = TextStyle(fontSize = 13.sp, color = KEYBOARD_TEXT_COLOR),
                    modifier = GlanceModifier.padding(start = 5.dp)
                        .clickable(onClick = androidx.glance.action.actionStartActivity<AboutActivity>())
                )
            }

            Box(
                modifier = GlanceModifier.width(arrowSlotWidth).height(GAME_PICKER_HEADER_HEIGHT_DP.dp),
                contentAlignment = Alignment.Center
            ) {
                if (p < (totalPages - 1)) {
                    Image(
                        ImageProvider(R.drawable.baseline_arrow_forward_ios_24),
                        "Forward",
                        modifier = GlanceModifier
                            .width(24.dp)
                            .height(24.dp)
                            .clickable(
                                actionRunCallback<ChangePageCallback>(
                                    actionParametersOf(page to (p + 1))
                                )
                            )
                    )
                }
            }
        }
        // Rows start right under the header (reads top-down like a book); any leftover
        // height collects below via the trailing spacer.
        for (index in 0..<ceil(pageGames.size / itemsPerRow.toDouble()).toInt()) {
            val isRecentRow = p == 0 && index == 0 && recent.isNotEmpty()
            Row(modifier = GlanceModifier.height(pickerLayout.rowHeightDp.dp).padding(bottom = 2.dp)
                .background(if (isRecentRow) DayNight(day = Color.Gray.copy(alpha = 0.22f), night = Color.White.copy(alpha = 0.16f))
                    else DayNight(day = Color.Transparent, night = Color.Transparent)).cornerRadius(8.dp)) {
                for (i in 0..<itemsPerRow) {
                    val game = pageGames.getOrNull(index * itemsPerRow + i)
                    if (game != null) {
                        RenderKeyboardGame(
                            game,
                            extension,
                            modifier = GlanceModifier.defaultWeight(),
                            rowHeightDp = pickerLayout.rowHeightDp,
                            posterHeightDp = pickerLayout.posterHeightDp,
                        )
                    } else {
                        Box(modifier = GlanceModifier.defaultWeight()) {  }
                    }
                }
            }
            if (isRecentRow) Box(GlanceModifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(DayNight(day = Color.Gray.copy(alpha = 0.5f), night = Color.White.copy(alpha = 0.28f))))
            }
        }
        Spacer(modifier = GlanceModifier.defaultWeight())
    }
}

@Composable
fun RenderKeyboardConfig(
    extension: MadridExtension?,
    game: Game,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxHeight()
            .background(DayNight(day = Color.White, night = Color.Transparent))
            .padding(1.dp),
    ) {
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(50.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(game.gamePoster(null)),
                    contentDescription = game.displayName(),
                    modifier = GlanceModifier
                        .width(42.dp)
                        .height(42.dp)
                        .padding(5.dp)
                        .cornerRadius(5.dp),
                    contentScale = ContentScale.Crop,
                )

                Text(
                    text = game.displayName(),
                    style = TextStyle(
                        fontSize = 21.sp,
                        color = KEYBOARD_TEXT_COLOR,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }

            Image(
                provider = ImageProvider(R.drawable.ios_back),
                contentDescription = "Back",
                modifier = GlanceModifier
                    .padding(start = 8.dp)
                    .width(30.dp)
                    .height(40.dp)
                    .clickable(
                        onClick = actionRunCallback<GoBackCallback>(),
                    ),
            )
        }

        Spacer(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(1.dp)
                .background(KEYBOARD_DIVIDER_COLOR),
        )

        game.Configuration(extension?.context)
    }
}

@OptIn(ExperimentalGlanceApi::class)
@Composable
fun RenderLiveExtension(
    extension: MadridExtension?, session: GameSession?, message: MadridMessage?, previewWidthDp: Int = 200, previewHeightDp: Int = 250) {
    val previewSubcaption =
        if (extension != null && session?.getGame() != null) {
            session.getGame()!!.getDisplaySubcaption(
                extension.context,
                session.currentMessage
            )
        } else {
            null
        }

    val captionAreaDp =
        if (previewSubcaption != null) 58 else 46

    val boardHeightDp = (previewHeightDp - captionAreaDp)
        .coerceAtLeast(1)

    val density = extension?.context
        ?.resources
        ?.displayMetrics
        ?.density
        ?: 1f

    val boardWidthPx = (previewWidthDp * density)
        .roundToInt()
        .coerceAtLeast(1)

    val boardHeightPx = (boardHeightDp * density)
        .roundToInt()
        .coerceAtLeast(1)

    Column(modifier = GlanceModifier.fillMaxHeight().let {
        if (extension != null) {
            val intent = Intent(extension.context, if (session?.getGame()?.isSupported(session.currentMessage) == true) session.getGame()!!.gameClass() else GameNotFound::class.java).apply {
                putExtra("SESSION", message?.session ?: "")
                putExtra("GAME", session?.getGame()?.getName())
                putExtra("DISPLAY_GAME", run {
                    val game = session?.currentMessage?.get("game")
                    val gameName = session?.currentMessage?.get("game_name")
                    when (game) {
                        "pool3" -> "8 Ball+"
                        "pool2" -> "9 Ball"
                        else -> gameName
                    }
                })
                data = "data://${message?.session}/${System.currentTimeMillis()}".toUri()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            it.clickable(onClick =
                actionStartActivity(intent)
            )
        } else {
            it
        }
    }, horizontalAlignment = Alignment.Horizontal.CenterHorizontally) {
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(boardHeightDp.dp)
        ) {
            val game = session?.getGame()
            val previewBitmap =
                if (extension != null && game is DynamicPreviewGame) {
                    game.gamePreviewBitmap(
                        context = extension.context,
                        message = session.currentMessage,
                        targetWidthPx = boardWidthPx,
                        targetHeightPx = boardHeightPx
                    )
                } else {
                    null
                }

            Image(
                if (previewBitmap != null) {
                    ImageProvider(previewBitmap)
                } else {
                    ImageProvider(game?.gamePoster(session.currentMessage) ?: R.drawable.empty)
                },
                game?.getName() ?: "Game",
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.fillMaxSize()
            )
            val winMode = session?.getGame()?.getWinStateImage(extension!!.context, session.currentMessage)
            if (winMode != null) {
                Image(
                    ImageProvider(winMode),
                    message?.caption ?: "Game Over",
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .padding(32.dp)
                )
            }
        }
        val displaySubtitle =
            if (extension != null && session?.getGame() != null) {
                session.getGame()!!.getDisplaySubtitle(extension.context, session.currentMessage)
            } else {
                message?.caption ?: "Game Name"
            }

        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(vertical = if (previewSubcaption != null) 6.dp else 10.dp),
            horizontalAlignment = Alignment.Horizontal.CenterHorizontally
        ) {
            Text(
                displaySubtitle.uppercase(),
                style = TextStyle(
                    fontSize = 16.sp,
                    color = fixedColor(Color.Gray),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold
                ),
                modifier = GlanceModifier.fillMaxWidth()
            )

            previewSubcaption?.let { subcaption ->
                Spacer(modifier = GlanceModifier.height(1.dp))

                Text(
                    subcaption.uppercase(),
                    style = TextStyle(
                        fontSize = 13.sp,
                        color = fixedColor(Color.Gray),
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = GlanceModifier.fillMaxWidth()
                )
            }
        }
    }
}
