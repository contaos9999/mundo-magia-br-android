package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class HousePointsTest {
    private val nothing = CompanionFacts(0, 0, 0, 0, 0, 0)

    @Test fun eachWayOfWinningIsCountedFromWhatWasSaved() {
        assertEquals(0, HousePoints.total(HouseFacts(0, 0, 0, 0, 0), nothing))
        val companion = nothing.copy(acceptedPractices = 12, completedLessons = 2, completedAdventures = 1, completedGames = 1, completedDuels = 1, wins = 1)
        val ledger = HousePoints.ledger(HouseFacts(10, 1, 1, 2, 3), companion)
        val medals = CompanionRewards.evaluate(companion).medals.size
        assertEquals(mapOf(HouseDeed.ENDING to 30, HouseDeed.MISSION to 75, HouseDeed.LESSON to 20, HouseDeed.GAME to 10, HouseDeed.MEDAL to 20 * medals,
            HouseDeed.PRACTICE to 10, HouseDeed.DUEL to 3, HouseDeed.WIN to 5), ledger)
        assertEquals(ledger.values.sum(), HousePoints.total(HouseFacts(10, 1, 1, 2, 3), companion))
        assertFails { HouseFacts(0, 0, 1, 0, 0) }
        assertFails { HouseFacts(-1, 0, 0, 0, 0) }
    }

    @Test fun theGlassFillsAndTurns() {
        assertEquals(0f to 0, HousePoints.glass(0))
        assertEquals(.5f to 0, HousePoints.glass(250))
        assertEquals(1f to 0, HousePoints.glass(500))
        assertEquals(1, HousePoints.glass(501).second)
        assertEquals(1f to 1, HousePoints.glass(1000))
    }

    @Test fun onlyRealDeedsAreAccepted() {
        assertEquals("story:egg:end_alt", DeedRecord.ending("egg", "end_alt", 5).deed)
        assertEquals("mission:5", DeedRecord.mission(5).deed)
        for ((deed, day) in listOf("story:egg:start" to 5L, "story:nada:end" to 5L, "mission:4" to 5L, "mission:-1" to -1L, "points:999" to 5L, "" to 0L))
            assertFails(deed) { DeedRecord(deed, day) }
    }
}
