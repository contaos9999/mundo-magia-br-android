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
    assertTrue(g.submit("protego"));assertTrue(g.submit("aguamenti"))
    assertTrue(g.state.finished);assertFalse(g.submit("aguamenti"));assertEquals(3,g.state.correct)
    assertFailsWith<IllegalArgumentException>{MiniGame(MiniGameKind.MEMORY,4)}
 }
 @Test fun quizNeverPenalizesWrongAnswer(){
    val g=MiniGame(MiniGameKind.SPELL_QUIZ);assertFalse(g.submit("nox"));assertEquals(0,g.state.correct);assertTrue(g.submit("lumos"))
 }
 @Test fun savedRoundsNeverChange(){
    fun answers(k:MiniGameKind)=(0..2).map{MiniGame(k,it).sequence()}
    assertEquals(listOf("lumos","reparo","accio"),answers(MiniGameKind.SPELL_QUIZ).map{it.first()})
    assertEquals(listOf("nox","protego","aguamenti"),answers(MiniGameKind.MASTER_QUIZ).map{it.first()})
    assertEquals(listOf(2,3,4),answers(MiniGameKind.MEMORY).map{it.size})
    assertEquals("Qual feitiço restaura objetos?",MiniGame(MiniGameKind.SPELL_QUIZ,1).question())
    assertEquals("",MiniGame(MiniGameKind.SPELL_QUIZ,3).question())
 }
 @Test fun replayVariesAndCanAlwaysBeWon(){
    for(kind in MiniGameKind.entries){
        val seen=mutableSetOf<List<String>>()
        repeat(60){seed->
            val g=MiniGame.replay(kind,kotlin.random.Random(seed))
            while(!g.state.finished){
                val s=g.sequence();seen+=s
                assertEquals(s.size,s.toSet().size);assertTrue(s.all{it in MiniGame.spells})
                if(kind==MiniGameKind.MEMORY)s.forEach{assertTrue(g.submit(it))}
                else{assertEquals(3,s.size);assertTrue(g.question().isNotEmpty());assertFalse(g.submit(s[1]));assertTrue(g.submit(s[0]))}
            }
            assertEquals(3,g.state.correct)
        }
        assertTrue(seen.size>10)
    }
 }
}
