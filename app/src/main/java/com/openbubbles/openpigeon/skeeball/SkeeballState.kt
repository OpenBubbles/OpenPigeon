package com.openbubbles.openpigeon.skeeball

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

/** The match between rolls. Blue rolls first, then the players take turns rolling a set. */
internal data class SkeeballState(
    val round: Int = 1,
    val ballsRolled: Int = 0,
    val blueScore: Int = 0,
    val redScore: Int = 0,
    val version: Int = SkeeballRules.CURRENT_VERSION,
) {
    val isClassic = version == 1

    // Version 1 broke ties by rolling one ball each until somebody won.
    val ballsPerTurn = if (!isClassic || round <= SkeeballRules.ROUNDS) SkeeballRules.BALLS_PER_TURN else 1
    val nextPlayer = if (ballsRolled / ballsPerTurn % 2 == 0) 1 else 2
    val isFinished = round > SkeeballRules.ROUNDS && ballsRolled == 0 && (!isClassic || blueScore != redScore)

    fun score(player: Int): Int {
        return if (player == 1) blueScore else redScore
    }

    fun encode(): String {
        return "$round,1,$ballsRolled,$blueScore,$redScore;"
    }

    fun settle(points: Int): SkeeballState {
        val endsRound = ballsRolled + 1 == 2 * ballsPerTurn
        return copy(
            round = if (endsRound) round + 1 else round,
            ballsRolled = if (endsRound) 0 else ballsRolled + 1,
            blueScore = blueScore + if (nextPlayer == 1) points else 0,
            redScore = redScore + if (nextPlayer == 2) points else 0,
        )
    }
}

/** One roll. Each frame of path holds x, z, height and points, which stay 0 until the ball scores. */
internal data class SkeeballRoll(
    val before: SkeeballState,
    val after: SkeeballState,
    val path: FloatArray,
    val points: Int,
) {
    companion object {
        const val STRIDE = 4
    }
}

internal object SkeeballRules {
    const val CURRENT_VERSION = 4
    const val ROUNDS = 3
    const val BALLS_PER_TURN = 3

    private const val INCH = 3f / 27.5f
    private const val BOWL_RADIUS = 19.5f / 2
    private const val BOWL_CENTER = 4.375f + 5.5f + BOWL_RADIUS
    private const val CUP_RADIUS = 5.75f / 2

    /** Each ring is x, z, radius and points. Versions 1 and 2 used separate targets. */
    val classicRings = floatArrayOf(
        -1.02f, 8.43f, 0.34f, 100f,
        1.02f, 8.43f, 0.34f, 100f,
        0f, 8.24f, 0.36f, 50f,
        0f, 7.51f, 0.36f, 40f,
        0f, 6.78f, 0.36f, 30f,
        0f, 6.05f, 0.36f, 20f,
        0f, 5.32f, 0.36f, 10f,
    )

    private val nestedRings = floatArrayOf(
        -1.035f, 8.31f, 0.242f, 100f,
        1.035f, 8.31f, 0.242f, 100f,
        0f, 8.01f, 0.286f, 50f,
        0f, 7.12f, 0.305f, 40f,
        0f, 6.39f, 0.342f, 30f,
        0f, 6.66f, 1.20f, 20f,
        0f, 6.25f, 1.49f, 10f,
    )

    // Measured from a real cabinet, in inches.
    private val cabinetRings = floatArrayOf(
        -10.875f * INCH, bankZ(37.875f), 2.4f * INCH - 0.067f, 100f,
        10.875f * INCH, bankZ(37.875f), 2.4f * INCH - 0.067f, 100f,
        0f, bankZ(BOWL_CENTER + BOWL_RADIUS + CUP_RADIUS + 1.75f), CUP_RADIUS * INCH - 0.067f, 50f,
        0f, bankZ(BOWL_CENTER + BOWL_RADIUS - CUP_RADIUS - 0.75f), CUP_RADIUS * INCH - 0.067f, 40f,
        0f, bankZ(18.5f), 3.4f * INCH - 0.067f, 30f,
        0f, bankZ(BOWL_CENTER), BOWL_RADIUS * INCH - 0.03f, 20f,
        0f, bankZ(4.375f + 13.75f), 1.47f, 10f,
    )

    private fun bankZ(inches: Float): Float {
        return 8.49f - (38f - inches) * INCH / 1.319f
    }

    fun rings(version: Int): FloatArray {
        return when {
            version < 3 -> classicRings
            version == 3 -> nestedRings
            else -> cabinetRings
        }
    }

    fun isSupported(version: String?): Boolean {
        return version in listOf("1", "2", "3", "4")
    }

    /** Turns a swipe into a move, or null if it wasn't a roll. */
    fun moveFromSwipe(sideways: Float, up: Float, version: Int = CURRENT_VERSION): String? {
        if (!sideways.isFinite() || !up.isFinite() || up < 0.24f || abs(sideways) > up) return null

        val power = if (version == 1) {
            (3.8f + up * 2.7f).coerceAtMost(12.5f)
        } else {
            (3.75f + up * 2.16f).coerceAtMost(11.25f)
        }
        val side = (power * sideways / up * 0.54f).coerceIn(-4.8f, 4.8f)

        return "${(side * 1000).roundToInt()},${(power * 1000).roundToInt()}"
    }

    fun simulate(state: SkeeballState, move: String): SkeeballRoll? {
        if (state.isFinished || move.length > 16) return null

        val parts = move.split(',')
        if (parts.size != 2) return null
        val velocityX = parts[0].toIntOrNull() ?: return null
        val velocityZ = parts[1].toIntOrNull() ?: return null
        if (velocityX !in -4800..4800 || velocityZ !in 4000..12500) return null

        val path = SkeeballNativePhysics.rollBall(
            rings(state.version),
            velocityX / 1000f,
            velocityZ / 1000f,
            state.version,
        ) ?: return null
        val points = max(0, path.last().toInt())

        return SkeeballRoll(state, state.settle(points), path, points)
    }

    /**
     * Simulates a roll, nudging a close miss sideways when the player is behind.
     * turnStart is the state before this turn's first ball, so points scored during the turn don't add help.
     */
    fun simulateWithAssist(
        state: SkeeballState,
        move: String,
        turnStart: SkeeballState,
    ): Pair<String, SkeeballRoll>? {
        val roll = simulate(state, move) ?: return null
        val original = move to roll

        val player = state.nextPlayer
        val deficit = min(
            turnStart.score(3 - player) - turnStart.score(player),
            state.score(3 - player) - state.score(player),
        )
        if (deficit <= 0) return original

        val isMiss = if (state.version >= 3) roll.points == 10 || roll.points == 20 else roll.points == 0
        if (!isMiss) return original

        val side = move.substringBefore(',').toInt()
        val power = move.substringAfter(',').toInt()
        val nudge = (power * 0.005f * min(1f, deficit / 150f)).roundToInt()
        if (nudge == 0) return original

        val missedBy = closestMiss(state, roll)
        if (missedBy == 0f) return original

        val adjusted = "${side - missedBy.sign.toInt() * nudge},$power"
        val assisted = simulate(state, adjusted) ?: return original
        if (assisted.points <= roll.points) return original

        return adjusted to assisted
    }

    /** How far to the side of the nearest ring the ball came down, or 0 if it hit a rail or wasn't close. */
    private fun closestMiss(state: SkeeballState, roll: SkeeballRoll): Float {
        val path = roll.path
        val rings = rings(state.version)
        val clearance = if (state.isClassic) 0.27f else 0.40f
        var missedBy = 0f
        var nearest = if (state.isClassic) 0.42f else 0.74f

        for (i in path.indices step SkeeballRoll.STRIDE) {
            val x = path[i]
            val z = path[i + 1]
            if (abs(x) > 1.34f) return 0f
            if (z < 4.5f || path[i + 2] > clearance + 0.86f * (z - 4.5f)) continue

            for (ring in rings.indices step 4) {
                val distance = hypot(x - rings[ring], (z - rings[ring + 1]) * 1.319f)
                if (distance < nearest) {
                    nearest = distance
                    missedBy = x - rings[ring]
                }
            }
            if (state.version >= 3) break
        }
        return missedBy
    }

    /** Replays every move in one turn, or null if any of them isn't allowed. */
    fun simulateTurn(start: SkeeballState, moves: String): List<SkeeballRoll>? {
        if (moves.isBlank() || moves.length > 54) return null

        var state = start
        val rolls = mutableListOf<SkeeballRoll>()
        for (move in moves.split(';')) {
            if (state.nextPlayer != start.nextPlayer || rolls.size == BALLS_PER_TURN) return null
            val roll = simulate(state, move) ?: return null
            rolls.add(roll)
            state = roll.after
        }
        return rolls
    }

    fun decodeState(raw: String, version: Int = CURRENT_VERSION): SkeeballState? {
        if (raw.length > 210 || !raw.endsWith(';')) return null

        val header = raw.dropLast(1).split(',').map { it.toIntOrNull() ?: return null }
        if (header.size != 5) return null
        val (round, firstPlayer, ballsRolled, blueScore, redScore) = header
        if (round !in 1..100000 || firstPlayer != 1 || ballsRolled < 0) return null
        if (blueScore !in 0..10000000 || redScore !in 0..10000000) return null
        if (blueScore % 10 != 0 || redScore % 10 != 0) return null

        val state = SkeeballState(round, ballsRolled, blueScore, redScore, version)
        if (ballsRolled >= 2 * state.ballsPerTurn) return null
        if (!state.isClassic) {
            if (round > ROUNDS + 1 || round == ROUNDS + 1 && ballsRolled != 0) return null
            if (max(blueScore, redScore) > 900) return null
        }
        return state
    }

    /** Reads the state out of a message, or null if the message isn't a valid turn. */
    fun readMessage(message: Map<String, String>): SkeeballState? {
        val number = message["num"]?.toIntOrNull() ?: return null
        if (number !in 1..100000 || message["game"] != "skeeball" || !isSupported(message["version"])) return null

        val sender = message["sender"]
        val player = 1 + number % 2
        if (message["player"] != player.toString() || sender.isNullOrBlank() || sender != message["player$player"]) return null
        if (message["player2"].isNullOrBlank()) return null
        if (number > 1 && (message["player1"].isNullOrBlank() || message["player1"] == message["player2"])) return null

        val state = decodeState(message["map"].orEmpty(), message.getValue("version").toInt()) ?: return null
        if (number == 1 && state.encode() != SkeeballState().encode()) return null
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
        before: SkeeballState,
        after: SkeeballState,
        moves: String,
        number: Int,
        senderId: String,
        avatar: String,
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
        )
        if (after.isFinished) {
            val outcome = after.score(player).compareTo(after.score(3 - player))
            updates["winner"] = "$senderId|$outcome"
        }
        return updates
    }
}
