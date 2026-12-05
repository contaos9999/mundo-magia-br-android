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
 @Test fun restoresAndUnlocksMasterOnlyAfterBothChallenges(){
    assertFalse(MiniGame.unlocked(MiniGameKind.MASTER_QUIZ,mapOf(MiniGameKind.MEMORY to 3)))
    assertTrue(MiniGame.unlocked(MiniGameKind.MASTER_QUIZ,mapOf(MiniGameKind.MEMORY to 3,MiniGameKind.SPELL_QUIZ to 3)))
    val g=MiniGame(MiniGameKind.MASTER_QUIZ,1,true)
    assertFalse(g.submit("protego"));g.pause(false)
    assertTrue(g.submit("protego"));assertTrue(g.submit("orchideous"))
    assertTrue(g.state.finished);assertFalse(g.submit("orchideous"));assertEquals(3,g.state.correct)
    assertFailsWith<IllegalArgumentException>{MiniGame(MiniGameKind.MEMORY,4)}
 }
 @Test fun quizNeverPenalizesWrongAnswer(){
    val g=MiniGame(MiniGameKind.SPELL_QUIZ);assertFalse(g.submit("nox"));assertEquals(0,g.state.correct);assertTrue(g.submit("lumos"))
 }
}
