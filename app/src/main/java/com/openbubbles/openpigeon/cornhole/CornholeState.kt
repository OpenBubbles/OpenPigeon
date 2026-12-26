package com.openbubbles.openpigeon.cornhole

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

/** The board between throws. bags holds x, z and points for every bag thrown this round. */
internal data class CornholeState(
    val round: Int = 1,
    val firstPlayer: Int = 1,
    val bagsThrown: Int = 0,
    val blueScore: Int = 0,
    val redScore: Int = 0,
    val bags: FloatArray = floatArrayOf(),
    val version: Int = CornholeRules.CURRENT_VERSION,
) {
    val isClassic = version == 1
    val nextPlayer = if (bagsThrown % 2 == 0) firstPlayer else 3 - firstPlayer
    val isFinished = max(blueScore, redScore) >= CornholeRules.WINNING_SCORE

    fun bagOwner(index: Int): Int {
        return if (index % 2 == 0) firstPlayer else 3 - firstPlayer
    }

    fun score(player: Int): Int {
        return if (player == 1) blueScore else redScore
    }

    fun encode(): String {
        val header = listOf(round, firstPlayer, bagsThrown, blueScore, redScore).joinToString(",")
        val positions = bags.joinToString(",") { (it * 10000).roundToInt().toString() }
        return "$header;$positions"
    }

    /** Adds the thrown bag. The eighth bag ends the round and scores the difference. */
    fun settle(newBags: FloatArray): CornholeState {
        val landed = copy(bagsThrown = bagsThrown + 1, bags = newBags)
        if (bagsThrown < CornholeRules.BAGS_PER_ROUND - 1) return landed

        val difference = landed.roundPoints(1) - landed.roundPoints(2)
        val scored = landed.copy(
            blueScore = blueScore + max(0, difference),
            redScore = redScore + max(0, -difference),
        )
        if (scored.isFinished) return scored

        return scored.copy(
            firstPlayer = when {
                difference == 0 -> firstPlayer
                difference > 0 -> 1
                else -> 2
            },
            round = round + 1,
            bagsThrown = 0,
            bags = floatArrayOf(),
        )
    }

    private fun roundPoints(player: Int): Int {
        return (0 until bags.size / 3)
            .filter { bagOwner(it) == player }
            .sumOf { max(0, bags[3 * it + 2].toInt()) }
    }
}

/** One throw. Each frame of path holds x, z, height and state for every bag on the board. */
internal data class CornholeThrow(
    val before: CornholeState,
    val after: CornholeState,
    val path: FloatArray,
    val points: Int,
    val stride: Int,
) {
    val landingFrame = (0 until path.size / stride).first { path[(it + 1) * stride - 1] != 0f }
    val endsRound = before.bagsThrown == CornholeRules.BAGS_PER_ROUND - 1

    val scoringBags = if (endsRound) {
        (0 until CornholeRules.BAGS_PER_ROUND).filter { path[path.size - stride + 4 * it + 3] > 0f }
    } else {
        emptyList()
    }
}

internal object CornholeRules {
    const val CURRENT_VERSION = 3
    const val WINNING_SCORE = 21
    const val BAGS_PER_ROUND = 8
    const val BAG_COLOR_KEY = "bag_color"
    const val BOARD_STYLE_KEY = "board_style"

    val BAG_COLORS = listOf("Default", "Sky", "Coral", "Lime", "Gold", "Violet", "Aqua")
    val BOARD_STYLES = listOf("Classic", "Sunburst", "Racing", "Walnut")

    private const val CLASSIC_HOLE_Z = 7.65f
    private const val HOLE_Z = 7.959375f

    fun isSupported(version: String?): Boolean {
        return version in listOf("1", "2", "3")
    }

    fun parseBagColor(value: String?): Int {
        return value?.toIntOrNull()?.takeIf { it in BAG_COLORS.indices } ?: 0
    }

    fun holeZ(isClassic: Boolean): Float {
        return if (isClassic) CLASSIC_HOLE_Z else HOLE_Z
    }

    /** Turns a swipe into a move, or null if it wasn't a throw. */
    fun moveFromSwipe(sideways: Float, up: Float, version: Int = CURRENT_VERSION): String? {
        if (!sideways.isFinite() || !up.isFinite() || up < 0.24f || abs(sideways) > up) return null

        val power = when {
            version == 1 -> (4.3f + up * 1.65f).coerceAtMost(10.5f)
            version == 2 || up <= 2f -> (4.55f + up * 0.77f).coerceAtMost(7.15f)
            up < 3f -> 6.09f + (up - 2f) * 0.32f
            else -> (6.41f + (up - 3f) * 0.125f).coerceAtMost(6.85f)
        }
        val sideFactor = if (version == 1) 0.54f else 0.115f
        val side = (power * sideways / up * sideFactor).coerceIn(-4.8f, 4.8f)

        return "${(side * 1000).roundToInt()},${(power * 1000).roundToInt()}"
    }

    fun simulate(state: CornholeState, move: String): CornholeThrow? {
        if (state.isFinished || move.length > 16) return null

        val parts = move.split(',')
        if (parts.size != 2) return null
        val velocityX = parts[0].toIntOrNull() ?: return null
        val velocityZ = parts[1].toIntOrNull() ?: return null
        if (!state.isClassic && (abs(velocityX.toLong()) > 830 || velocityZ > 7150)) return null
        if (velocityX !in -4800..4800 || velocityZ !in 4000..10500) return null

        val path = CornholeNativePhysics.throwBag(
            state.bags,
            velocityX / 1000f,
            velocityZ / 1000f,
            state.version,
        ) ?: return null

        // Rounded the way it is sent, so both phones continue from the same positions.
        val stride = (state.bagsThrown + 1) * 4
        val newBags = FloatArray(3 * (state.bagsThrown + 1)) {
            val offset = path.size - stride + it / 3 * 4
            val value = path[offset + if (it % 3 == 2) 3 else it % 3]
            (value * 10000).roundToInt() / 10000f
        }
        val points = max(0, path.last().toInt())

        return CornholeThrow(state, state.settle(newBags), path, points, stride)
    }

    /** Simulates a throw, nudging a close miss sideways when the player is behind. */
    fun simulateWithAssist(state: CornholeState, move: String): Pair<String, CornholeThrow>? {
        val thrown = simulate(state, move) ?: return null
        val original = move to thrown

        val player = state.nextPlayer
        val deficit = state.score(3 - player) - state.score(player)
        if (deficit <= 0 || thrown.points != 1) return original

        val side = move.substringBefore(',').toInt()
        val power = move.substringAfter(',').toInt()
        val nudge = (power * 0.005f * min(1f, deficit / 10f)).roundToInt()
        if (nudge == 0) return original

        val missedBy = closestMiss(state, thrown)
        if (missedBy == 0f) return original

        val adjusted = "${side - missedBy.sign.toInt() * nudge},$power"
        val assisted = simulate(state, adjusted) ?: return original
        if (assisted.points <= thrown.points) return original
        if (!leavesBagsAlone(state, thrown, assisted)) return original

        return adjusted to assisted
    }

    /** How far to the side the sliding bag was when it passed closest to the hole. */
    private fun closestMiss(state: CornholeState, thrown: CornholeThrow): Float {
        val path = thrown.path
        var missedBy = 0f
        var nearest = 0.42f

        for (i in thrown.stride - 4 until path.size step thrown.stride) {
            if (path[i + 3] != 1f) continue
            val distance = hypot(path[i], path[i + 1] - holeZ(state.isClassic))
            if (distance < nearest) {
                nearest = distance
                missedBy = path[i]
            }
        }
        return missedBy
    }

    private fun leavesBagsAlone(
        state: CornholeState,
        thrown: CornholeThrow,
        assisted: CornholeThrow,
    ): Boolean {
        val path = thrown.path
        val assistedPath = assisted.path

        for (i in state.bags.indices step 3) {
            val offset = i / 3 * 4
            val a = path.size - thrown.stride + offset
            val b = assistedPath.size - assisted.stride + offset

            if (path[a] != state.bags[i] || path[a + 1] != state.bags[i + 1] || path[a + 3] != state.bags[i + 2]) return false
            if (assistedPath[b] != path[a] || assistedPath[b + 1] != path[a + 1] || assistedPath[b + 3] != path[a + 3]) return false
        }
        return true
    }

    /** Replays every move in one turn, or null if any of them isn't allowed. */
    fun simulateTurn(start: CornholeState, moves: String): List<CornholeThrow>? {
        if (moves.isBlank() || moves.length > 54) return null

        var state = start
        val throws = mutableListOf<CornholeThrow>()
        for (move in moves.split(';')) {
            if (state.nextPlayer != start.nextPlayer || throws.size == 3) return null
            val thrown = simulate(state, move) ?: return null
            throws.add(thrown)
            state = thrown.after
        }
        return throws
    }

    fun decodeState(raw: String, version: Int = CURRENT_VERSION): CornholeState? {
        if (raw.length > 210 || ';' !in raw) return null

        val header = raw.substringBefore(';').split(',').map { it.toIntOrNull() ?: return null }
        if (header.size != 5) return null
        val (round, firstPlayer, bagsThrown, blueScore, redScore) = header
        if (round !in 1..100000 || firstPlayer !in 1..2 || bagsThrown !in 0..BAGS_PER_ROUND) return null
        if (blueScore < 0 || redScore < 0 || max(blueScore, redScore) > 32) return null

        val bagData = raw.substringAfter(';')
        val bags = if (bagData.isEmpty()) {
            floatArrayOf()
        } else {
            bagData.split(',').map { (it.toIntOrNull() ?: return null) / 10000f }.toFloatArray()
        }

        val state = CornholeState(round, firstPlayer, bagsThrown, blueScore, redScore, bags, version)
        if (bags.size != 3 * bagsThrown || state.isFinished != (bagsThrown == BAGS_PER_ROUND)) return null
        for (i in bags.indices step 3) {
            val x = bags[i]
            val z = bags[i + 1]
            val points = bags[i + 2]
            if (abs(x) > 12 || z !in 0f..20f || points !in listOf(-1f, 1f, 3f)) return null
            if (points == 1f && (abs(x) > 1.32f || z !in 5.4f..8.55f)) return null
        }
        return state
    }

    /** Reads the state out of a message, or null if the message isn't a valid turn. */
    fun readMessage(message: Map<String, String>): CornholeState? {
        val number = message["num"]?.toIntOrNull() ?: return null
        if (number !in 1..100000 || message["game"] != "cornhole" || !isSupported(message["version"])) return null

        val sender = message["sender"]
        val player = 1 + number % 2
        if (message["player"] != player.toString() || sender.isNullOrBlank() || sender != message["player$player"]) return null
        if (message["player2"].isNullOrBlank()) return null
        if (number > 1 && (message["player1"].isNullOrBlank() || message["player1"] == message["player2"])) return null

        val state = decodeState(message["map"].orEmpty(), message.getValue("version").toInt()) ?: return null
        if (number == 1 && state.encode() != CornholeState().encode()) return null
        if (message["score1"] != state.blueScore.toString() || message["score2"] != state.redScore.toString()) return null

        if (state.isFinished) {
            val outcome = state.score(player).compareTo(state.score(3 - player))
            if (message["winner"] != "$sender|$outcome") return null
        } else if (message.containsKey("winner") || state.nextPlayer == player) {
            return null
        }
        return state
    }

    fun buildUpdates(
        before: CornholeState,
        after: CornholeState,
        moves: String,
        number: Int,
        senderId: String,
        avatar: String,
        bagColor: Int = 0,
    ): Map<String, String> {
        val player = before.nextPlayer
        val updates = mutableMapOf(
            "num" to (number + 1).toString(),
            "sender" to senderId,
            "player" to player.toString(),
            "player$player" to senderId,
            "avatar$player" to avatar,
            "map" to after.encode(),
            "score1" to after.blueScore.toString(),
            "score2" to after.redScore.toString(),
            "move" to moves,
            "replay" to before.encode(),
            "bag$player" to (bagColor.takeIf { it in BAG_COLORS.indices } ?: 0).toString(),
        )
        if (after.isFinished) {
            val outcome = after.score(player).compareTo(after.score(3 - player))
            updates["winner"] = "$senderId|$outcome"
        }
        return updates
    }
}
