package br.com.mundomagia.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The mission of the day and the points of the house, counted from what was really saved. */
@RunWith(AndroidJUnit4::class)
class HouseCupTest {
    @get:Rule val compose = screenRule()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LocalDatabase::class.java).build()
    private val one = ProfileRow(UUID.randomUUID().toString(), "Aprendiz", "RIGHT", "ravenclaw")
    private val two = ProfileRow(UUID.randomUUID().toString(), "Irmã", "RIGHT", "ravenclaw")
    private val other = ProfileRow(UUID.randomUUID().toString(), "Visita", "RIGHT", "slytherin")
    init { runBlocking { listOf(one, two, other).forEach { db.dao().createProfile(it) } } }
    @After fun close() = db.close()

    private fun day(kind: MissionKind) = (20_500L..20_510L).first { DailyMission.of(it, MissionDay(0, 0, 0, 28)).kind == kind }.let(LocalDate::ofEpochDay)
    private fun noon(date: LocalDate) = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun points(id: String) = runBlocking { db.dao().houseMembers("ravenclaw").first().single { it.id == id }.points }
    private suspend fun practice(at: Long, right: Boolean = true) = db.dao().recordAttempt(PracticeRow(UUID.randomUUID().toString(), one.id, LabGesture.UP.id, right, true, at))

    @Test fun eachWayGivesPointsOnceAndRepetitionHasADailyLimit() = runBlocking {
        assertEquals(0, points(one.id))
        // The medal of the first right movement comes with it.
        practice(1_000); practice(1_001, right = false)
        assertEquals(1 + 20, points(one.id))
        repeat(30) { practice(2_000L + it) }
        assertEquals(10 + 40, points(one.id))
        practice(86_400_000L + 1)
        assertEquals(11 + 40, points(one.id))
        // The same ending counts once, the other one counts again.
        val before = points(one.id)
        val date = day(MissionKind.PRACTICE)
        repeat(2) { HouseJourney.ending(db, one.id, "library", "end", date) }
        HouseJourney.ending(db, one.id, "library", "end_alt", date)
        assertEquals(before + 30, points(one.id))
        // What was saved before the points existed is not lost and is not counted twice.
        db.dao().saveAdventure(AdventureProgressRow(one.id, "library", 1, "end", false))
        db.dao().saveAdventure(AdventureProgressRow(two.id, "river", 1, "end", false))
        assertEquals(before + 30 + 20, points(one.id))
        assertEquals(15 + 20, points(two.id))
        assertEquals(setOf(one.id, two.id), db.dao().houseMembers("ravenclaw").first().map { it.id }.toSet())
    }

    @Test fun missionIsFinishedOnceByWhatWasDoneThatDay() = runBlocking {
        val date = day(MissionKind.PRACTICE)
        repeat(2) { practice(noon(date) + it) }
        practice(noon(date.minusDays(1)))
        assertEquals(2, HouseJourney.look(db, one.id, date).done)
        assertFalse(HouseJourney.settle(db, one.id, date))
        practice(noon(date) + 9)
        assertTrue(HouseJourney.settle(db, one.id, date))
        assertFalse(HouseJourney.settle(db, one.id, date))
        assertTrue(HouseJourney.look(db, one.id, date).settled)
        assertFalse(HouseJourney.look(db, two.id, date).settled)
        assertEquals(1, db.dao().houseMembers("ravenclaw").first().single { it.id == one.id }.facts.missions)
    }

    @Test fun storyOfTheDayAlsoCountsWhenItWasAlreadyKnown() = runBlocking {
        val date = day(MissionKind.STORY)
        val story = HouseJourney.look(db, one.id, date).mission.story!!
        HouseJourney.ending(db, one.id, story.id, "end", date.minusDays(1))
        assertFalse(HouseJourney.look(db, one.id, date).settled)
        HouseJourney.ending(db, one.id, AdventureBook.stories.first { it.id != story.id }.id, "end", date)
        assertFalse(HouseJourney.look(db, one.id, date).settled)
        HouseJourney.ending(db, one.id, story.id, "end", date)
        assertTrue(HouseJourney.look(db, one.id, date).settled)
    }

    @Test fun letterLeadsToTheMissionAndSaysWhenItIsDone() {
        val mission = DailyMission.of(day(MissionKind.PRACTICE).toEpochDay(), MissionDay(0, 0, 0, 28))
        var shown by mutableStateOf(HouseJourney.Today(mission, 1, false))
        var went: DailyMission? = null
        var closed = 0
        compose.setContent { MaterialTheme { MissionLetter(shown, "ravenclaw", { went = it }) { closed++ } } }
        compose.onNodeWithText("1 de 3 feitos").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Vale 25 pontos para a casa Corvinal.").assertExists()
        compose.onNodeWithText("Ir agora").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(mission, went); shown = shown.copy(done = 3, settled = true) }
        compose.onNodeWithText("Ir agora").assertDoesNotExist()
        compose.onNodeWithText("Continuar no castelo").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, closed) }
    }

    @Test fun hourglassPageShowsEveryWayAndWhoBroughtThePoints() {
        runBlocking { practice(1_000); db.dao().saveAdventure(AdventureProgressRow(two.id, "river", 1, "end", false)) }
        compose.setContent { MaterialTheme { houseMembers(db, "ravenclaw")?.let { HousePointsPage(it, "ravenclaw", one.id) {} } } }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("56 pontos").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Pontos da Corvinal").assertExists()
        for (way in HouseDeed.entries) compose.onNodeWithText(way.title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Irmã", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Visita", substring = true).assertDoesNotExist()
    }

    @Test fun everyStoryHasItsOwnPlaceAndEveryRivalItsOwnFace() {
        assertEquals(AdventureBook.stories.map { it.id }.toSet(), storyStages.keys)
        assertEquals(32, storyStages.values.flatMap { listOf(it.before, it.after) }.toSet().size)
        assertEquals(DuelRival.entries.size, DuelRival.entries.map(::rivalPicture).toSet().size)
    }
}
