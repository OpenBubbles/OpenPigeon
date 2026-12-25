package com.openbubbles.openpigeon.bocce

import kotlin.math.*

internal object Bocce {
    const val WIDTH = 4.8f
    const val HEIGHT = 10.8f
    const val CENTER = 5.4f
    const val GOAL = 7
    const val EACH = 4
    const val MAX_SPEED = 7f
    const val IMPACTS = 2*481
    private const val MAX_THROWS = 24
    private val native by lazy { System.loadLibrary("openbubblesextension") }
    private external fun roll(start: FloatArray, vx: Float, vy: Float, impacts: FloatArray?): FloatArray?

    fun encode(p: FloatArray) = p.joinToString(",") { (it*10000).roundToInt().toString() }

    /** Positions as x,y pairs, the jack first. */
    fun decode(raw: String, count: Int): FloatArray? {
        if (raw.length > 150 || count !in 0..9) return null
        if (count == 0) return if (raw.isEmpty()) FloatArray(0) else null
        val parts = raw.split(',')
        if (parts.size != count*2) return null
        val p = FloatArray(parts.size)
        for (i in p.indices) {
            val n = parts[i].toIntOrNull() ?: return null
            val bound = if (i%2 == 0) WIDTH else HEIGHT
            val r = if (i < 2) 0.11f else 0.17f
            p[i] = n/10000f
            if (p[i] !in r..bound-r) return null
        }
        return p
    }

    fun distance(p: FloatArray, i: Int, x: Float = p[0], y: Float = p[1]) = hypot(p[2*i]-x,p[2*i+1]-y)

    fun launch(p: FloatArray): FloatArray {
        for (row in 0..2) for (slot in 0..8) {
            val x = 2.4f + (if (slot%2 == 0) -1 else 1)*((slot+1)/2)*0.48f
            val y = 9.62f+row*0.44f
            if ((0 until p.size/2).all { distance(p,it,x,y) > 0.4f }) return p + floatArrayOf(x,y)
        }
        error("No launch position")
    }

    fun flick(dx: Float, dy: Float): FloatArray? {
        val speed = hypot(dx,dy)
        if (!speed.isFinite() || speed < 0.85f || -dy < speed*0.20f) return null
        val scale = (speed*0.28f).coerceIn(1.2f,MAX_SPEED)/speed
        return floatArrayOf(dx*scale,dy*scale)
    }

    /** Frames of x, y and spin for every ball. */
    fun simulate(p: FloatArray, vx: Float, vy: Float, impacts: FloatArray? = null): FloatArray? {
        native
        return roll(p,vx,vy,impacts)
    }

    /** Where everything stopped, rounded the way it is sent so both phones continue from the same spot. */
    fun rest(path: FloatArray, count: Int): FloatArray {
        val at = path.size-3*count
        return FloatArray(2*count) { (path[at+it/2*3+it%2]*10000).roundToInt()/10000f }
    }

    private fun gaps(p: FloatArray, owners: String, who: Char) =
        owners.indices.filter { owners[it] == who }.map { (distance(p,it+1)*10000).roundToInt() }

    /** Ball indices that score, nearest first. All belong to one player. */
    fun scoring(p: FloatArray, owners: String): List<Int> {
        val best = listOf('1','2').map { gaps(p,owners,it).minOrNull() ?: Int.MAX_VALUE }
        if (best[0] == best[1]) return emptyList()
        val who = if (best[0] < best[1]) '1' else '2'
        val limit = max(best[0],best[1])
        return owners.indices.filter { owners[it] == who && (distance(p,it+1)*10000).roundToInt() < limit }
            .map { it+1 }.sortedBy { distance(p,it) }
    }

    /** One throw: its speed and where everything stopped. */
    class Throw(val vx: Float, val vy: Float, val balls: FloatArray) {
        fun encoded() = "$vx,$vy/${encode(balls)}"
    }

    data class State(val blue: Int, val red: Int, val end: Int, val starter: Int, val owners: String, val balls: FloatArray) {
        val finished get() = max(blue,red) >= GOAL
        fun left(player: Int) = EACH-owners.count { it == '0'+player }

        /** The starter throws the jack and the first ball. After that, whoever is farther away throws. */
        val next: Int get() {
            if (owners.isEmpty()) return starter
            val a = gaps(balls,owners,'1').minOrNull() ?: Int.MAX_VALUE
            val b = gaps(balls,owners,'2').minOrNull() ?: Int.MAX_VALUE
            val farther = if (a == b) owners.last()-'0' else if (a > b) 1 else 2
            return if (left(farther) > 0) farther else 3-farther
        }
        val jack get() = balls.isEmpty()
        val thrown get() = if (jack) owners else owners+next

        fun start() = launch(balls)

        fun land(settled: FloatArray): State {
            if (jack) return copy(balls=settled)
            val all = thrown
            if (all.length < 2*EACH) return copy(owners=all,balls=settled)
            val won = scoring(settled,all)
            if (won.isEmpty()) return State(blue,red,end+1,starter,"",FloatArray(0))
            val who = all[won[0]-1]-'0'
            return State(blue+if (who==1) won.size else 0,red+if (who==2) won.size else 0,end+1,who,"",FloatArray(0))
        }

        fun fields() = mapOf("map" to encode(balls),"owners" to owners,"score1" to blue.toString(),
            "score2" to red.toString(),"end" to end.toString(),"starter" to starter.toString())
        fun encoded() = "$blue,$red,$end,$starter/$owners/${encode(balls)}"
        fun same(other: State) = encoded() == other.encoded()
    }

    val FRESH = State(0,0,1,1,"",FloatArray(0))

    private fun state(a: String?, b: String?, end: String?, starter: String?, owners: String?, map: String?): State? {
        val blue = a?.toIntOrNull() ?: return null
        val red = b?.toIntOrNull() ?: return null
        val number = end?.toIntOrNull() ?: return null
        val first = starter?.toIntOrNull() ?: return null
        if (owners == null || map == null || number !in 1..100000 || first !in 1..2) return null
        if (min(blue,red) !in 0 until GOAL || max(blue,red) > GOAL+EACH-1 || blue+red > (number-1)*EACH) return null
        if (owners.length >= 2*EACH || owners.any { it !in "12" }) return null
        val balls = decode(map,if (map.isEmpty() && owners.isEmpty()) 0 else owners.length+1) ?: return null
        val s = State(blue,red,number,first,owners,balls)
        return if (min(s.left(1),s.left(2)) < 0 || s.finished && !s.jack) null else s
    }

    fun throws(before: State, raw: String): List<Throw>? {
        if (raw.isEmpty()) return emptyList()
        val parts = raw.split('~')
        if (parts.size > MAX_THROWS) return null
        var s = before
        return parts.map { part ->
            val halves = part.split('/')
            if (halves.size != 2 || s.finished) return null
            val v = halves[0].split(',').map { it.toFloatOrNull() ?: return null }
            if (v.size != 2 || !v[0].isFinite() || !v[1].isFinite() || v[1] >= 0 || hypot(v[0],v[1]) > MAX_SPEED+0.01f) return null
            val t = Throw(v[0],v[1],decode(halves[1],s.balls.size/2+1) ?: return null)
            if (s.jack && t.balls[1] >= CENTER) return null
            s = s.land(t.balls)
            t
        }
    }

    /** A sent turn: the board before it, every throw made, and the board after it. */
    class Turn(val num: Int, val state: State, val before: State, val throws: List<Throw>) {
        val finished get() = state.finished

        fun updates(after: State, thrown: List<Throw>, seat: Int, sender: String, avatar: String): Map<String,String> {
            val out = after.fields().toMutableMap()
            out += mapOf("num" to (num+1).toString(),"player" to seat.toString(),"player$seat" to sender,"sender" to sender,
                "avatar$seat" to avatar,"replay" to state.encoded()+"~"+thrown.joinToString("~") { it.encoded() })
            if (after.finished) out["winner"] = sender + if ((after.blue > after.red) == (seat == 1)) "|1" else "|-1"
            return out
        }
    }

    fun read(data: Map<String,String>): Turn? {
        val num = data["num"]?.toIntOrNull() ?: return null
        if (num !in 1..100000 || data["game"] != "bocce" || data["version"] != "2") return null
        val player = 1+num%2
        if (data["player"] != player.toString() || data["sender"].isNullOrBlank() || data["player$player"] != data["sender"]) return null
        if (data["player2"].isNullOrBlank() || num > 1 && (data["player1"].isNullOrBlank() || data["player1"] == data["player2"])) return null
        val s = state(data["score1"],data["score2"],data["end"],data["starter"],data["owners"],data["map"]) ?: return null
        val winner = if (s.finished) data["sender"] + if ((s.blue > s.red) == (player == 1)) "|1" else "|-1" else null
        if (data["winner"] != winner) return null
        if (num == 1) return if (s.same(FRESH)) Turn(1,s,s,emptyList()) else null
        val raw = data["replay"].orEmpty()
        if (raw.length > 6000 || !s.finished && s.next == player) return null
        val parts = raw.substringBefore('~').split('/')
        val head = parts[0].split(',')
        if (parts.size != 3 || head.size != 4) return null
        val before = state(head[0],head[1],head[2],head[3],parts[1],parts[2]) ?: return null
        val list = throws(before,raw.substringAfter('~',"")) ?: return null
        if (list.isEmpty() || before.next != player) return null
        var check = before
        for (t in list) {
            if (check.next != player) return null
            check = check.land(t.balls)
        }
        return if (check.same(s)) Turn(num,s,before,list) else null
    }
}
