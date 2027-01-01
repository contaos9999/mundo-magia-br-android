package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class CompanionRewardsTest{
    @Test fun deterministicUniqueMedalsAcrossAllActivities(){
        val start=CompanionFacts(0,0,0,0,0,0)
        val empty=CompanionRewards.evaluate(start)
        assertEquals(1,empty.level);assertTrue(empty.medals.isEmpty())
        val complete=CompanionFacts(10,SchoolBook.allLessons.size,AdventureBook.stories.size,MiniGameKind.entries.size,2,1)
        val earned=CompanionRewards.evaluate(complete)
        assertEquals(11,earned.medals.size);assertEquals(11,earned.medals.map{it.id}.toSet().size)
        assertEquals(earned,CompanionRewards.evaluate(complete))
        assertEquals(earned,CompanionRewards.evaluate(complete.copy(acceptedPractices=99,completedDuels=100,wins=50)))
        assertTrue(earned.level>empty.level)
        val four=CompanionRewards.evaluate(start.copy(completedAdventures=4)).medals.map{it.id}
        assertEquals(listOf("adventure.first","adventure.all"),four,"Quem já tinha a medalha das quatro aventuras continua com ela")
        assertFails{CompanionFacts(0,999,0,0,0,0)}
        assertFails{CompanionFacts(0,0,0,0,1,2)}
    }
}
