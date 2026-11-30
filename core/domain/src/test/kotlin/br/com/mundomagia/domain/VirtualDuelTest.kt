package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class VirtualDuelTest {
 @Test fun rejectsWrongTurnReplayAndPhysicalSource(){
   val g=VirtualDuel("m","a","b",100)
   val e=DuelEvent("1","m","a",0,DuelMove.DEFEND,Source.SIMULATED,Context.GAME,100)
   assertFalse(g.play(e.copy(source=Source.REAL),101));assertFalse(g.play(e.copy(context=Context.LAB),101))
   assertFalse(g.play(e.copy(playerId="b"),101));assertTrue(g.play(e,101))
   assertFalse(g.play(e,102));assertTrue(g.play(e.copy(eventId="2",playerId="b",turn=1,move=DuelMove.ATTACK),102))
   assertEquals(92,g.state.first.life);assertFalse(g.state.first.shield)
   assertFalse(g.play(e.copy(eventId="3",turn=2),6000));g.stop()
   assertFalse(g.play(e.copy(eventId="4",turn=2,issuedAt=6001),6001))
 }
 @Test fun deterministicCompletionAndRankingDedup(){
   val g=VirtualDuel("m","a","virtual-bot",100);val ranking=VirtualDuelRanking()
   assertFalse(ranking.record(g))
   while(g.state.outcome==null){val i=g.state.turn;assertTrue(g.play(DuelEvent("e"+i,"m",g.actor(),i,if(i%2==0)DuelMove.ATTACK else DuelMove.REST,Source.SIMULATED,Context.GAME,100+i.toLong()),100+i.toLong()))}
   assertEquals(DuelOutcome.FIRST_WINS,g.state.outcome);assertTrue(ranking.record(g));assertFalse(ranking.record(g));assertEquals(listOf("a" to 3),ranking.standings())
 }
}
