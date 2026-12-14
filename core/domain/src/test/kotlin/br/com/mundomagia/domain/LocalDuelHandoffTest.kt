package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class LocalDuelHandoffTest{
    @Test fun sharedDeviceRequiresNewHandoffForEachTurnAndRejectsWrongActor(){
        val game=VirtualDuel("match","first","second",1000)
        val handoff=LocalDuelHandoff(game.matchId)
        assertFalse(handoff.consume(game,"first",0))
        assertFalse(handoff.confirm(game,"second",0))
        assertTrue(handoff.confirm(game,"first",0))
        assertFalse(handoff.consume(game,"second",0))
        assertTrue(handoff.consume(game,"first",0))
        assertFalse(handoff.consume(game,"first",0))
        assertTrue(game.play(DuelEvent("1","match","first",0,DuelMove.ATTACK,Source.SIMULATED,Context.GAME,1100),1100))
        assertFalse(handoff.confirm(game,"first",1))
        assertFalse(handoff.consume(game,"second",1))
        assertTrue(handoff.confirm(game,"second",1))
        assertTrue(handoff.consume(game,"second",1))
        handoff.stop();game.stop()
        assertFalse(handoff.confirm(game,"second",1))
        assertFalse(handoff.consume(game,"second",1))
    }
}
