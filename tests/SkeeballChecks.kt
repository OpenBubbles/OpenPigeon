package com.openbubbles.openpigeon.skeeball

import kotlin.math.hypot
import kotlin.random.Random

private fun points(state: SkeeballState, move: String): Int {
    return SkeeballRules.simulate(state, move)!!.points
}

fun main() {
    val lane = SkeeballState()

    checkMoves(lane)
    checkRings(lane)
    checkRimBounce(lane)
    checkScoreSpread(lane)
    checkEndings(lane)
    checkAimAssist(lane)
    playMatches()
}

private fun checkMoves(lane: SkeeballState) {
    check(SkeeballRules.moveFromSwipe(1f, 0f) == null)
    check(SkeeballRules.simulate(lane, "NaN,8000") == null)
    check(lane.version == 4 && !SkeeballRules.isSupported("5"))
}

private fun checkRings(lane: SkeeballState) {
    val scores = listOf(0, 10, 20, 30, 40, 50, 100)
    val moves = listOf("0,4000", "0,5200", "0,7500", "0,8400", "0,9500", "0,10700", "1220,11000")
    check(moves.map { points(lane, it) } == scores)
    check(points(lane, "500,7500") == 20 && points(lane, "900,7500") == 10)
    check(points(lane, "0,11200") == 10 && points(lane, "-1220,11000") == 100)
    check(points(lane, "500,6800") > 0)

    val version2 = lane.copy(version = 2)
    val version2Moves = listOf("0,4000", "0,5200", "0,6800", "0,8100", "0,9600", "0,10800", "930,11000")
    check(version2Moves.map { points(version2, it) } == scores)
    check(points(version2, "500,6800") == 10)
    check(points(lane.copy(version = 3), "980,10850") == 100)
    check(points(lane.copy(version = 1), "500,6800") == 0)

    // The 50 cup sits above the 20 ring, and the 40 cup fits inside it above the 30.
    val rings = SkeeballRules.rings(lane.version)
    val rimTop = rings[21] + (rings[22] + 0.03f) / 1.319f
    check(rings[9] - (rings[10] + 0.067f) / 1.319f > rimTop)
    check(rings[13] + (rings[14] + 0.067f) / 1.319f < rimTop && rings[13] > rings[17])
}

private fun checkRimBounce(lane: SkeeballState) {
    val rings = SkeeballRules.rings(lane.version)
    val glance = SkeeballRules.simulate(lane, "980,10850")!!
    check(glance.points == 20 && points(lane, "-980,10850") == 20)

    val path = glance.path
    var deflected = false
    for (i in 4 until path.size step 4) {
        val z = path[i + 1]
        if (z < 4.5f) continue

        val height = path[i + 2] - (0.12f + 0.86f * (z - 4.5f))
        val distance = hypot(path[i] - rings[4], (z - rings[5]) * 1.319f) - rings[6] - 0.037f
        check(hypot(distance, height - 0.075f) >= 0.176f)
        if (z > 8f && path[i] < path[i - 4] - 0.03f) {
            deflected = true
        }
    }
    check(deflected)
}

private fun checkScoreSpread(lane: SkeeballState) {
    val totals = IntArray(11)
    for (velocityZ in 4800..11250 step 100) {
        for (velocityX in -1300..1300 step 100) {
            val points = points(lane, "$velocityX,$velocityZ")
            check(points in listOf(10, 20, 30, 40, 50, 100))
            totals[points / 10]++
        }
    }
    check(totals[1] + totals[2] > totals.sum() / 2 && totals[10] in 1..totals.sum() / 20)
    println("Skee-Ball scores by tens: ${totals.toList()}")
}

private fun checkEndings(lane: SkeeballState) {
    val tied = lane.copy(round = 3, ballsRolled = 5, blueScore = 120, redScore = 100).settle(20)
    check(tied.isFinished && SkeeballRules.simulate(tied, "0,6800") == null)
    check(!tied.copy(version = 1).isFinished)

    val before = lane.copy(round = 3, ballsRolled = 3, blueScore = 120, redScore = 100)
    val draw = SkeeballRules.buildUpdates(before, tied, "0,4000;0,4000;0,7500", 6, "two", "")
    check(draw["winner"] == "two|0" && "bag1" !in draw && "bag2" !in draw)

    val message = draw + mapOf("version" to "4", "game" to "skeeball", "player1" to "one")
    check(SkeeballRules.readMessage(message)?.isFinished == true)
}

private fun checkAimAssist(lane: SkeeballState) {
    fun assist(state: SkeeballState, move: String, turnStart: SkeeballState = state): Pair<String, SkeeballRoll> {
        return SkeeballRules.simulateWithAssist(state, move, turnStart)!!
    }

    val initial = SkeeballState(round = 2, version = 1)
    val near = "345,10900"
    val slightlyBehind = initial.copy(redScore = 30)
    val behind = initial.copy(redScore = 150)
    val farBehind = initial.copy(redScore = 300)

    check(assist(initial, near).first == near)
    check(assist(initial.copy(blueScore = 150), near).first == near)
    check(assist(initial, near, behind).first == near)

    val (sent, helped) = assist(behind, near)
    check(sent.substringAfter(',') == near.substringAfter(','))
    check(helped.points > points(behind, near))
    check(SkeeballRules.simulateTurn(behind, sent)!!.single().path.contentEquals(helped.path))
    check(assist(farBehind, near).first == sent)
    check(assist(behind, "-$near").first == "-$sent")
    check(assist(behind, "2300,7800").first == "2300,7800")

    val smallNudge = assist(slightlyBehind, near).first.substringBefore(',').toInt()
    check(smallNudge in sent.substringBefore(',').toInt() + 1 until near.substringBefore(',').toInt())

    // Points the opponent just scored this round don't count as being behind.
    val secondPlayer = initial.copy(ballsRolled = 3, blueScore = 150)
    check(assist(secondPlayer, near, initial).first == near)
    check(assist(secondPlayer, near, initial.copy(blueScore = 150)).first == sent)

    val current = lane.copy(redScore = 150)
    val (move, roll) = assist(current, "201,8200")
    check(move != "201,8200" && roll.points > points(current, "201,8200"))
    check(SkeeballRules.simulateTurn(current, move)!!.single().path.contentEquals(roll.path))
}

private fun playMatches() {
    val random = Random(43)
    var rolls = 0
    var assists = 0

    repeat(25) {
        val message = mutableMapOf(
            "num" to "1",
            "version" to SkeeballRules.CURRENT_VERSION.toString(),
            "player" to "2",
            "sender" to "two",
            "player2" to "two",
            "game" to "skeeball",
            "map" to SkeeballState().encode(),
            "score1" to "0",
            "score2" to "0",
        )
        var state = SkeeballRules.readMessage(message)!!

        while (!state.isFinished) {
            val number = message.getValue("num").toInt()
            check(number < 1500)
            val player = state.nextPlayer
            val start = state
            val roundStart = if (start.ballsRolled > 0) {
                SkeeballRules.decodeState(message.getValue("replay"))!!
            } else {
                start
            }
            val moves = mutableListOf<String>()

            do {
                val move = SkeeballRules.moveFromSwipe(
                    random.nextFloat() * 1.5f - 0.75f,
                    0.8f + 2.5f * random.nextFloat(),
                )!!
                val (sent, roll) = SkeeballRules.simulateWithAssist(state, move, roundStart)!!
                if (sent != move) {
                    check(state.score(player) < state.score(3 - player))
                    check(sent.substringAfter(',') == move.substringAfter(','))
                    assists++
                }
                check(roll.path.size % SkeeballRoll.STRIDE == 0 && roll.path.all { it.isFinite() } && roll.path.last() != 0f)

                state = roll.after
                moves.add(sent)
                val restored = SkeeballRules.simulateTurn(start, moves.joinToString(";"))!!.last()
                check(restored.path.contentEquals(roll.path) && restored.after.encode() == state.encode())
                rolls++
            } while (!state.isFinished && player == state.nextPlayer)

            message.putAll(
                SkeeballRules.buildUpdates(
                    before = start,
                    after = state,
                    moves = moves.joinToString(";"),
                    number = number,
                    senderId = if (player == 1) "one" else "two",
                    avatar = "",
                )
            )
            val parsed = checkNotNull(SkeeballRules.readMessage(message)) { message.toString() }
            val replayStart = SkeeballRules.decodeState(message.getValue("replay"))!!
            val replay = SkeeballRules.simulateTurn(replayStart, message.getValue("move"))!!
            check(parsed.encode() == state.encode() && replay.last().after.encode() == state.encode())
            check(SkeeballRules.readMessage(message + ("map" to "broken")) == null)
        }
        check("winner" in message)
    }

    println("Skee-Ball: 25 matches, $rolls rolls, $assists assists")
}
