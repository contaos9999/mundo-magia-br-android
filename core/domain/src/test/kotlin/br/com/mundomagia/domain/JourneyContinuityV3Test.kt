package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class JourneyContinuityV3Test {
    @Test fun archivedDuelMedalsPreserveLevelWithoutBecomingActiveAwards(){
        val live=CompanionRewards.evaluate(CompanionFacts(10,1,1,1,1,1))
        val recovered=CompanionRewards.evaluate(CompanionFacts(10,1,1,1,0,0,1,1))
        assertEquals(live.level,recovered.level)
        assertEquals(live.stage,recovered.stage)
        assertEquals(live.medals.map{it.id}.toSet(),(recovered.medals+recovered.archivedMedals).map{it.id}.toSet())
        assertEquals(setOf("duel.first","duel.win"),recovered.archivedMedals.map{it.id}.toSet())
        val playedAgain=CompanionRewards.evaluate(CompanionFacts(10,1,1,1,1,1,1,1))
        assertEquals(live.level,playedAgain.level);assertTrue(playedAgain.archivedMedals.isEmpty())
    }
}
