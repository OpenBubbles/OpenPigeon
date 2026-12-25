package com.openbubbles.openpigeon.bocce

import kotlin.math.*
import kotlin.random.Random

fun main() {
    val random = Random(19)
    check(Bocce.flick(0f,0f)==null && Bocce.flick(1f,1f)==null && Bocce.flick(0f,-1f)!=null)
    check(Bocce.flick(0f,-20f)!![1]<Bocce.flick(0f,-10f)!![1])
    check(hypot(Bocce.flick(9f,-90f)!![0],Bocce.flick(9f,-90f)!![1]) <= Bocce.MAX_SPEED+0.001f)

    // Scoring: jack at 0,0. Balls are x,y pairs.
    fun score(owners: String, vararg x: Float) = Bocce.scoring(floatArrayOf(0f,0f)+x.flatMap { listOf(it,0f) }.toFloatArray(),owners)
    check(score("12",1f,1f).isEmpty())
    check(score("1212",3f,4f,2f,5f)==listOf(3,1))
    check(score("1221",3f,1f,2f,4f)==listOf(2,3))
    check(score("111",3f,1f,2f)==listOf(2,3,1))

    // Turn order: starter throws the jack and first ball, then the farther player throws.
    fun state(owners: String, vararg x: Float) = Bocce.State(0,0,1,2,owners,floatArrayOf(0f,0f)+x.flatMap { listOf(it,0f) }.toFloatArray())
    check(Bocce.FRESH.next==1 && Bocce.FRESH.jack)
    check(state("").next==2)
    check(state("2",1f).next==1)
    check(state("21",1f,2f).next==1)
    check(state("21",2f,1f).next==2)
    check(state("21",1f,1f).next==1 && state("12",1f,1f).next==2)
    check(state("21111",1f,2f,2f,2f,2f).next==2)
    val tie = state("2111122",1f,2f,2f,2f,2f,3f,3f)
    check(tie.next==2)
    val done = tie.land(tie.balls+floatArrayOf(0.5f,0f))
    check(done.red==2 && done.blue==0 && done.starter==2 && done.end==2 && done.jack)
    val even = tie.copy(starter=1,balls=floatArrayOf(0f,0f)+FloatArray(14){ if (it%2==0) 1f else 0f }).land(FloatArray(18){ if (it>1 && it%2==0) 1f else 0f })
    check(even.starter==1 && even.end==2 && even.blue+even.red==0)

    // Physics
    val hits = FloatArray(Bocce.IMPACTS)
    val replayHits = FloatArray(Bocce.IMPACTS)
    for (v in listOf(1.2f,2f,3f,4f,5f,6f,7f)) {
        val path = Bocce.simulate(Bocce.launch(FloatArray(0)),0f,-v,hits)!!
        val y = Bocce.rest(path,1)[1]
        println("speed $v: stops at y=$y after ${(path.size/3-1)/60f}s, rail hits ${hits.indices.count { it%2==1 && hits[it]>0.1f }}")
    }
    val jack = floatArrayOf(2.4f,5f)
    val hit = Bocce.rest(Bocce.simulate(Bocce.launch(jack),0f,-5f,hits)!!,2)
    check(hit[1]<4.8f && hits.indices.any { it%2==0 && hits[it]>0.1f })
    val glance = Bocce.simulate(Bocce.launch(floatArrayOf(2.4f,2f,2.55f,5f)),0f,-5f)!!
    check(abs(Bocce.rest(glance,3)[2]-2.55f)>0.1f)
    check(Bocce.simulate(floatArrayOf(0f,0f),1f,-3f)==null)
    check(Bocce.simulate(Bocce.launch(jack),Float.NaN,-1f)==null)

    var shots = 0
    var longest = 0
    var most = 0
    var size = 0
    var frames = 0
    var again = 0
    var turnsPlayed = 0
    val matches = 60
    repeat(matches) {
        var msg = mapOf("player" to "2","player2" to "red","sender" to "red","game" to "bocce","version" to "2","num" to "1","replay" to "")+Bocce.FRESH.fields()
        var turn = Bocce.read(msg)!!
        while (!turn.finished) {
            check(turn.num<600)
            val seat = 1+(turn.num+1)%2
            check(turn.state.next==seat && turn.state.encoded()==turn.state.encoded())
            var s = turn.state
            val thrown = mutableListOf<Bocce.Throw>()
            while (!s.finished && s.next==seat) {
                val start = s.start()
                val v = Bocce.flick(random.nextFloat()*4-2,-9-random.nextFloat()*9)!!
                val path = Bocce.simulate(start,v[0],v[1],hits)!!
                val n = start.size/2
                check(path.size%(n*3)==0 && path.all { it.isFinite() })
                val t = Bocce.Throw(v[0],v[1],Bocce.rest(path,n))
                if (s.jack && t.balls[1]>=Bocce.CENTER) { again++; continue }
                check(Bocce.decode(Bocce.encode(t.balls),n)!!.contentEquals(t.balls))
                thrown += t
                // A game closed mid-turn picks up exactly where it was.
                val saved = Bocce.throws(turn.state,thrown.joinToString("~") { it.encoded() })!!
                val before = saved.dropLast(1).fold(turn.state) { a,b -> a.land(b.balls) }
                check(before.same(s))
                check(path.contentEquals(Bocce.simulate(before.start(),saved.last().vx,saved.last().vy,replayHits)))
                check(hits.contentEquals(replayHits))
                frames = max(frames,path.size/(n*3)-1)
                s = s.land(t.balls)
                shots++
            }
            val update = turn.updates(s,thrown,seat,if (seat==1) "blue" else "red","")
            size = max(size,update.getValue("replay").length)
            most = max(most,thrown.size)
            msg = msg+update
            turn = checkNotNull(Bocce.read(msg)) { msg.toString() }
            check(turn.state.same(s) && turn.throws.size==thrown.size)
            turnsPlayed++
            check(Bocce.read(msg+("score1" to "6"))==null || s.blue==6)
            check(Bocce.read(msg+("replay" to "wrong"))==null && Bocce.read(msg+("map" to "1,2"))==null)
        }
        check("winner" in msg && max(turn.state.blue,turn.state.red) in 7..10)
        longest = max(longest,turn.num)
    }
    println("Bocce: $matches matches, $turnsPlayed turns, $shots throws, $again short jacks; longest match $longest turns, most throws in a turn $most, longest replay $size chars, longest roll $frames frames")
}
