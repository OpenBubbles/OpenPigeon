package com.openbubbles.openpigeon.cornhole

import kotlin.math.abs
import kotlin.random.Random

private fun landingPoints(thrown: CornholeThrow, bag: Int): Float {
    return thrown.path[thrown.path.size - thrown.stride + bag * 4 + 3]
}

private fun peakHeight(thrown: CornholeThrow): Float {
    return thrown.path.toList().chunked(4).maxOf { it[2] }
}

fun main() {
    val board = CornholeState()

    checkMoves(board)
    checkThrows(board)
    checkBagColors(board)
    checkScoring(board)
    checkOldVersions(board)
    checkAimAssist(board)
    playMatches()
}

private fun checkMoves(board: CornholeState) {
    check(CornholeRules.moveFromSwipe(0f, -1f) == null)
    check(CornholeRules.simulate(board, "1,14000") == null)
    check(board.version == 3 && !CornholeRules.isSupported("4"))
}

private fun checkThrows(board: CornholeState) {
    for (side in listOf(-100, 100)) {
        val slide = CornholeRules.simulate(board, "$side,6100")!!
        val path = slide.path
        val landing = slide.landingFrame * 4
        val apex = (0 until landing step 4).maxBy { path[it + 2] }
        check(apex in 4 until landing && slide.points == 1)

        // One smooth arc up and down, then a slide along the board.
        for (i in 4..landing step 4) {
            check(if (i <= apex) path[i + 2] >= path[i - 2] else path[i + 2] <= path[i - 2])
        }
        for (i in landing until path.size step 4) {
            check(path[i + 3] == 1f && abs(path[i + 2] - (0.225f + 0.15f * (path[i + 1] - 5.4f))) < 0.00001f)
        }
        check((slide.after.bags[0] - path[landing]) * side > 0 && slide.after.bags[1] > path[landing + 1])
    }

    val long = CornholeRules.simulate(board, "0,6750")!!
    check(long.points == 0 && long.path.indices.step(4).any { long.path[it + 3] == -2f })

    val hole = CornholeRules.simulate(board, "0,6450")!!
    check(hole.points == 3 && hole.path.indices.step(4).any { hole.path[it + 3] == 2f })

    check(CornholeRules.simulate(board, "0,6000")!!.points == 1)
    check(CornholeRules.simulate(board, "0,7000")!!.points == 0)
    check(CornholeRules.simulate(board, CornholeRules.moveFromSwipe(0f, 1.5f)!!)!!.after.bags[1] < 5.4f)

    // A second bag pushes the first one off the side.
    val edge = CornholeRules.simulate(board, "195,5950")!!.after
    val hit = CornholeRules.simulate(edge, "195,6100")!!
    check(edge.bags[2] == 1f && hit.after.bags[2] == -1f && hit.after.bags[5] == 1f)
    check(hit.path.indices.step(8).any { hit.path[it + 3] == -2f })
}

private fun checkBagColors(board: CornholeState) {
    check(listOf(null, "-1", "7", "Violet").all { CornholeRules.parseBagColor(it) == 0 })

    val message = mutableMapOf("bag2" to "3")
    var state = board
    for ((turn, color) in listOf(1, 2, 3, 4, 5, 6, 0).withIndex()) {
        val player = state.nextPlayer
        val opponentColor = message["bag${3 - player}"]
        val thrown = CornholeRules.simulate(state, "0,6000")!!
        message.putAll(CornholeRules.buildUpdates(state, thrown.after, "0,6000", turn + 1, "p$player", "", color))
        check(message["bag${3 - player}"] == opponentColor)
        check(CornholeRules.parseBagColor(message["bag$player"]) == color)
        state = thrown.after
    }
}

private fun checkScoring(board: CornholeState) {
    val bags = floatArrayOf(
        0f, 7.65f, 3f,
        0f, 7f, 1f,
        0f, 6f, 1f,
        0f, 5f, -1f,
        0f, 7.65f, 3f,
        0f, 2f, -1f,
        0f, 2f, -1f,
        0f, 7.65f, 3f,
    )
    val scored = board.copy(bagsThrown = 7).settle(bags)
    check(scored.blueScore == 3 && scored.redScore == 0 && scored.firstPlayer == 1 && scored.bagsThrown == 0)
    check(board.copy(firstPlayer = 2, bagsThrown = 7, redScore = 18).settle(bags).isFinished)
}

private fun checkOldVersions(board: CornholeState) {
    val low = CornholeRules.simulate(board.copy(version = 1), "0,7300")!!
    val arc = CornholeRules.simulate(board.copy(version = 2), "0,6450")!!
    check(low.points == 3 && arc.points == 3)
    check(peakHeight(arc) > peakHeight(low))
}

private fun checkAimAssist(board: CornholeState) {
    fun assist(state: CornholeState, move: String): Pair<String, CornholeThrow> {
        return CornholeRules.simulateWithAssist(state, move)!!
    }

    val initial = CornholeState(round = 2, version = 1)
    val near = "284,7350"
    val slightlyBehind = initial.copy(redScore = 2)
    val behind = initial.copy(redScore = 10)
    val farBehind = initial.copy(redScore = 20)

    check(assist(initial, near).first == near)
    check(assist(initial.copy(blueScore = 10, redScore = 0), near).first == near)

    val (sent, helped) = assist(behind, near)
    check(sent.substringAfter(',') == near.substringAfter(','))
    check(helped.points > CornholeRules.simulate(behind, near)!!.points)
    check(CornholeRules.simulateTurn(behind, sent)!!.single().path.contentEquals(helped.path))
    check(assist(farBehind, near).first == sent)
    check(assist(behind, "-$near").first == "-$sent")
    check(assist(behind, "2300,7800").first == "2300,7800")

    val smallNudge = assist(slightlyBehind, near).first.substringBefore(',').toInt()
    check(smallNudge in sent.substringBefore(',').toInt() + 1 until near.substringBefore(',').toInt())

    val lastBag = behind.copy(firstPlayer = 2, bagsThrown = 7, bags = FloatArray(21) { if (it % 3 == 2) -1f else 0f })
    check(assist(lastBag, near).first == sent)

    val current = board.copy(redScore = 10)
    val (move, thrown) = assist(current, "51,6400")
    check(move != "51,6400" && thrown.points > CornholeRules.simulate(current, "51,6400")!!.points)
    check(CornholeRules.simulateTurn(current, move)!!.single().path.contentEquals(thrown.path))
}

private fun playMatches() {
    val random = Random(43)
    var throws = 0
    var assists = 0
    var bagsMoved = 0
    var bagsKnockedOff = 0
    var roundsCounted = 0

    repeat(25) {
        val message = mutableMapOf(
            "num" to "1",
            "version" to CornholeRules.CURRENT_VERSION.toString(),
            "player" to "2",
            "sender" to "two",
            "player2" to "two",
            "game" to "cornhole",
            "map" to CornholeState().encode(),
            "score1" to "0",
            "score2" to "0",
        )
        var state = CornholeRules.readMessage(message)!!

        while (!state.isFinished) {
            val number = message.getValue("num").toInt()
            check(number < 1500)
            val player = state.nextPlayer
            val start = state
            val moves = mutableListOf<String>()

            do {
                val move = CornholeRules.moveFromSwipe(
                    random.nextFloat() * 1.4f - 0.7f,
                    1.4f + 1.5f * random.nextFloat(),
                )!!
                val (sent, thrown) = CornholeRules.simulateWithAssist(state, move)!!
                if (sent != move) {
                    check(state.score(player) < state.score(3 - player))
                    check(sent.substringAfter(',') == move.substringAfter(','))
                    assists++
                }

                val path = thrown.path
                val lastFrame = path.size - thrown.stride
                check(path.size % thrown.stride == 0 && path.all { it.isFinite() } && path.last() != 0f)
                if (state.bags.indices.any { it % 3 != 2 && path[lastFrame + it / 3 * 4 + it % 3] != state.bags[it] }) {
                    bagsMoved++
                }
                if (thrown.endsRound) {
                    check(thrown.scoringBags.all { landingPoints(thrown, it) in listOf(1f, 3f) })
                    roundsCounted++
                }
                bagsKnockedOff += (0 until state.bagsThrown).count {
                    state.bags[it * 3 + 2] == 1f && landingPoints(thrown, it) == -1f
                }

                state = thrown.after
                moves.add(sent)
                val restored = CornholeRules.simulateTurn(start, moves.joinToString(";"))!!.last()
                check(restored.path.contentEquals(path) && restored.after.encode() == state.encode())
                throws++
            } while (!state.isFinished && player == state.nextPlayer)

            message.putAll(
                CornholeRules.buildUpdates(
                    before = start,
                    after = state,
                    moves = moves.joinToString(";"),
                    number = number,
                    senderId = if (player == 1) "one" else "two",
                    avatar = "",
                )
            )
            val parsed = checkNotNull(CornholeRules.readMessage(message)) { message.toString() }
            val replayStart = CornholeRules.decodeState(message.getValue("replay"))!!
            val replay = CornholeRules.simulateTurn(replayStart, message.getValue("move"))!!
            check(parsed.encode() == state.encode() && replay.last().after.encode() == state.encode())
            check(CornholeRules.readMessage(message + ("map" to "broken")) == null)
        }
        check("winner" in message)
    }

    check(bagsMoved > 0 && bagsKnockedOff > 0 && roundsCounted > 0)
    println("Cornhole: 25 matches, $throws throws, $assists assists, $bagsMoved moved bags, $bagsKnockedOff knocked off, $roundsCounted rounds counted")
}
