package com.openbubbles.openpigeon.util

import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerHiderTest {
    private fun assertHidden(expected: String, line: String) = assertEquals(expected, AnswerHider.hide(line))

    @Test
    fun hidesSecretWordButKeepsGuesses() {
        assertHidden("New game! data://?game=questions&answer=[hidden]&num=2",
            "New game! data://?game=questions&answer=ice%20cream&num=2")
        assertHidden("replay_state is_my_turn=true answer=[hidden] qcount=3",
            "replay_state is_my_turn=true answer=ice cream qcount=3")
        assertHidden("message: {game=questions, answer=[hidden], num=2}",
            "message: {game=questions, answer=ice cream, num=2}")
        assertHidden("""raw={"answer":"[hidden]","questions":"Is it a dog?"}""",
            """raw={"answer":"a \"big\" dog","questions":"Is it a dog?"}""")
        assertHidden("""raw={"answer":["[hidden]"],"num":"2"}""", """raw={"answer":["dog"],"num":"2"}""")
        assertHidden("""{"p":"{\"answer\":\"[hidden]\",\"n\":1}"}""", """{"p":"{\"answer\":\"dog\",\"n\":1}"}""")
        assertHidden("""raw={"answer":"[hidden]""", """raw={"answer":"ice cre""")
    }

    @Test
    fun hidesShipsButKeepsShots() {
        assertHidden("""raw={"bullets1":"0,1","ships1":"[hidden]","skip_ships":"[hidden]","replay":"3,4"}""",
            """raw={"bullets1":"0,1","ships1":"pos:1,2&rot:0|pos:3,3","skip_ships":"pos:1,1","replay":"3,4"}""")
    }

    @Test
    fun hidesWordGameLetters() {
        assertHidden("?game=hunt&letters=[hidden]&words1=4&words_list1=[hidden]",
            "?game=hunt&letters=ABCD&words1=4&words_list1=CAB,BAD")
        assertHidden("{game=wordbites, letters=, build=xY, level=[hidden], version=0, words_list1=[hidden], words_list2=}",
            "{game=wordbites, letters=, build=xY, level=0|2|4|O&0|6|6|I, version=0, words_list1=HOME|TENT|, words_list2=}")
        assertHidden("letters_loaded letters=[hidden]", "letters_loaded letters=ABCDEF")
    }

    @Test
    fun hidesLockedInMoves() {
        assertHidden("head=hp1:3,hp2:2,pos1:[hidden],pos2:[hidden],target1:[hidden],target2:[hidden]",
            "head=hp1:3,hp2:2,pos1:-1,pos2:1,target1:-1,target2:2")
        assertHidden("hpOpp=3 oppPos=[hidden] oppTarget=[hidden] selected=1", "hpOpp=3 oppPos=1 oppTarget=2 selected=1")
        assertHidden("game=knock&replay=board:0#-1.5,100.0,1,[hidden]#35.0,-9.0,2,[hidden]|shoot:1",
            "game=knock&replay=board:0#-1.5,100.0,1,0.0,1.2,55.5#35.0,-9.0,2,3.1,0.5,80.0|shoot:1")
        assertHidden("Crazy8: move mover=2 played=5 raw=[hidden]", "Crazy8: move mover=2 played=5 raw=-1,-1|d|3,4")
    }

    @Test
    fun keepsEverythingElse() {
        for (line in listOf(
            "question_added idx=4 text=Is the answer ice cream? qcount=4",
            "question_logic waiting_for_own_answer=false",
            "New game! data://?game=chess&replay=board:1,2,1,4,5|move:3,4",
            "New game! data://?game=pool&replay=1.5,2.5,1,0.5,0.5",
            "mode=1 lang=en letters=16 player=1",
            """raw={"answer":"","num":"1"}""",
            "replay_state answer=",
            "replay_state answer= qcount=0",
            "battery level=80 charging=true",
        )) assertHidden(line, line)
    }
}
