package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class MiniGameTest {
 @Test fun memorySequenceAndRetry(){
    val g=MiniGame(MiniGameKind.MEMORY);assertTrue(g.submit("lumos"));assertFalse(g.submit("accio"));assertEquals(0,g.state.round)
    g.pause(true);assertFalse(g.submit("lumos"));g.pause(false)
    while(!g.state.finished){val seq=g.sequence();seq.forEach{assertTrue(g.submit(it))}}
    assertEquals(3,g.state.correct);assertFalse(g.submit("lumos"))
 }
 @Test fun quizNeverPenalizesWrongAnswer(){
    val g=MiniGame(MiniGameKind.SPELL_QUIZ);assertFalse(g.submit("nox"));assertEquals(0,g.state.correct);assertTrue(g.submit("lumos"))
 }
}
