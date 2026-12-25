package com.openbubbles.openpigeon.bocce

import kotlin.math.*

internal object Bocce {
    const val WIDTH = 4.8f
    const val HEIGHT = 10.8f
    const val GOAL = 7
    private val native by lazy { System.loadLibrary("openbubblesextension") }
    private external fun roll(start: FloatArray, vx: Float, vy: Float, impacts: FloatArray?): FloatArray?

    fun rack(end: Int) = floatArrayOf(floatArrayOf(2.4f, 1.56f, 3.24f)[(end-1)%3], 2.14f)
    fun encode(p: FloatArray) = p.joinToString(",") { (it*10000).roundToInt().toString() }

    fun decode(raw: String, count: Int): FloatArray? {
        if (raw.length > 150 || count !in 1..9) return null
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
        val scale = (speed*0.43f).coerceIn(2.2f,12.5f)/speed
        return floatArrayOf(dx*scale,dy*scale)
    }

    fun simulate(p: FloatArray, vx: Float, vy: Float, impacts: FloatArray? = null): FloatArray? {
        native
        return roll(p,vx,vy,impacts)
    }

    fun points(p: FloatArray): Int {
        val distances = (1 until p.size/2).map { (distance(p,it)*10000).roundToInt() }
        val blue = distances.filterIndexed { i,_ -> i%2 == 0 }
        val red = distances.filterIndexed { i,_ -> i%2 == 1 }
        val a = blue.minOrNull() ?: Int.MAX_VALUE
        val b = red.minOrNull() ?: Int.MAX_VALUE
        return blue.count { it < b } - red.count { it < a }
    }

    data class Turn(val num: Int, val blue: Int, val red: Int, val balls: FloatArray) {
        val shots = num-1
        val end = shots/8+1
        val finished = max(blue,red) >= GOAL
        val next = 1+shots%2
        fun court() = if (shots > 0 && shots%8 == 0 && !finished) rack(end) else balls

        fun updates(settled: FloatArray, start: FloatArray, v: FloatArray, sender: String, avatar: String): Map<String,String> {
            val score = if (settled.size == 18) points(settled) else 0
            val a = blue + max(0,score)
            val b = red + max(0,-score)
            val replay = encode(start)+";"+v[0]+";"+v[1]
            val out = mutableMapOf("num" to (num+1).toString(), "player" to next.toString(), "player$next" to sender, "sender" to sender,
                "avatar$next" to avatar, "map" to encode(settled), "replay" to replay, "score1" to a.toString(), "score2" to b.toString())
            if (max(a,b) >= GOAL) out["winner"] = sender + if ((a > b) == (next == 1)) "|1" else "|-1"
            return out
        }

        fun playback(raw: String, impacts: FloatArray? = null): FloatArray? {
            if (num == 1 || raw.length > 200) return null
            val parts = raw.split(';')
            if (parts.size != 3) return null
            val start = decode(parts[0],balls.size/2) ?: return null
            return simulate(start,parts[1].toFloatOrNull() ?: return null,parts[2].toFloatOrNull() ?: return null,impacts)
        }
    }

    fun read(data: Map<String,String>): Turn? {
        val num = data["num"]?.toIntOrNull() ?: return null
        if (num !in 1..100000 || data["game"] != "bocce" || data["version"] != "1") return null
        val player = (1+num%2).toString()
        if (data["player"] != player || data["sender"].isNullOrBlank() || data["player$player"] != data["sender"]) return null
        if (num > 1 && (data["player1"].isNullOrBlank() || data["player1"] == data["player2"])) return null
        if (data["player2"].isNullOrBlank()) return null
        val a = data["score1"]?.toIntOrNull() ?: return null
        val b = data["score2"]?.toIntOrNull() ?: return null
        if (min(a,b) !in 0 until GOAL || max(a,b) > GOAL+3 || a+b > (num-1)/8*4) return null
        val balls = decode(data["map"].orEmpty(),if (num == 1) 1 else 2+(num-2)%8) ?: return null
        if (max(a,b) >= GOAL) {
            if (balls.size != 18 || data["winner"] != data["sender"] + if (a>b) "|-1" else "|1") return null
        } else if ("winner" in data) return null
        return Turn(num,a,b,balls)
    }
}
