package com.openbubbles.openpigeon.bocce

import kotlin.math.*
import kotlin.random.Random

fun main() {
    val random = Random(19)
    var shots = 0
    var matches = 0
    check(Bocce.flick(0f,0f)==null && Bocce.flick(1f,1f)==null && Bocce.flick(0f,-1f)!=null)
    check(Bocce.flick(0f,-20f)!![1]<Bocce.flick(0f,-10f)!![1])
    check(Bocce.points(floatArrayOf(0f,0f,1f,0f,1f,0f))==0)
    check(Bocce.points(floatArrayOf(0f,0f,1f,0f,3f,0f,2f,0f,4f,0f))==2)
    check(Bocce.points(floatArrayOf(0f,0f,3f,0f,1f,0f,4f,0f,2f,0f)) == -2)
    val hits = FloatArray(722)
    val replayHits = FloatArray(722)
    val launch = Bocce.launch(Bocce.rack(1))
    val direct = Bocce.simulate(launch,0f,-8f,hits)!!
    check(hits.indexOfFirst { it > 0.025f } in 120..200 step 2)
    Bocce.simulate(launch,6f,-3f,hits)
    check(hits.indexOfFirst { it > 0.025f } in 41..65 step 2)
    Bocce.simulate(launch,0f,-2f,hits)
    check(hits.all { it == 0f })
    check(abs(direct[direct.size-3]-2.14f)>0.1f)
    check(Bocce.simulate(floatArrayOf(0f,0f),1f,-3f)==null)
    check(Bocce.simulate(Bocce.launch(Bocce.rack(1)),Float.NaN,-1f)==null)
    for (game in 1..30) {
        val msg = mutableMapOf("player" to "2","player2" to "red","sender" to "red","game" to "bocce","version" to "1","num" to "1","score1" to "0","score2" to "0","map" to Bocce.encode(Bocce.rack(1)))
        var turn = Bocce.read(msg)!!
        while (!turn.finished) {
            check(turn.shots<400)
            val start = Bocce.launch(turn.court())
            val v = Bocce.flick(random.nextFloat()*12-6,-4-random.nextFloat()*28)!!
            val path = Bocce.simulate(start,v[0],v[1],hits)!!
            val saved = v.joinToString(",").split(',').map { it.toFloat() }
            val resumed = Bocce.launch(Bocce.read(msg)!!.court())
            check(path.contentEquals(Bocce.simulate(resumed,saved[0],saved[1])))
            val size = start.size
            check(path.size%size == 0 && path.size/size in 2..361)
            val last = path.copyOfRange(path.size-size,path.size)
            val update = turn.updates(last,start,v,if(turn.next==1) "blue" else "red","")
            msg.putAll(update)
            turn = checkNotNull(Bocce.read(msg)) { msg.toString() }
            val replay = turn.playback(msg.getValue("replay"),replayHits)!!
            check(hits.contentEquals(replayHits))
            check(replay.size == path.size && replay.indices.all { abs(path[it]-replay[it])<0.001f })
            check(turn.playback("wrong")==null && Bocce.read(msg+("map" to "1,2"))==null)
            shots++
        }
        check("winner" in msg && turn.shots%8==0)
        matches++
    }
    println("Bocce: $matches matches, $shots throws and replays")
}
