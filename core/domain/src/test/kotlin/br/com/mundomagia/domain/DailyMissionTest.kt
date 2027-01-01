package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class DailyMissionTest {
    private val quiet = MissionDay(0, 0, 0, 10)

    @Test fun everyDayHasOneMissionAndTheWholeBookIsVisited() {
        val days = (20_000L until 20_200L).map { DailyMission.of(it, quiet) }
        assertEquals(days, (20_000L until 20_200L).map { DailyMission.of(it, quiet) })
        assertEquals(MissionKind.entries.toSet(), days.map { it.kind }.toSet())
        assertEquals(AdventureBook.stories.toSet(), days.mapNotNull { it.story }.toSet())
        assertTrue(days.zipWithNext().none { (a, b) -> a.kind == b.kind && a.story == b.story })
        assertTrue(days.all { (it.story != null) == (it.kind == MissionKind.STORY) && it.text.isNotBlank() && it.done(quiet) == 0 })
        assertFails { DailyMission.of(-1, quiet) }
    }

    @Test fun theMissionIsDoneByWhatWasReallyPlayed() {
        fun first(kind: MissionKind) = (20_000L..20_010L).map { DailyMission.of(it, quiet) }.first { it.kind == kind }
        val practice = first(MissionKind.PRACTICE)
        assertEquals(2, practice.done(quiet.copy(practices = 2)))
        assertEquals(practice.goal, practice.done(quiet.copy(practices = 50)))
        assertEquals(1, first(MissionKind.DUEL).done(quiet.copy(duels = 4)))
        val story = first(MissionKind.STORY)
        assertEquals(0, story.done(quiet.copy(stories = AdventureBook.stories.map { it.id }.toSet() - story.story!!.id)))
        assertEquals(1, story.done(quiet.copy(stories = setOf(story.story.id))))
    }

    @Test fun whoFinishedTheSchoolTrainsInsteadAndTheLastLessonStillCounts() {
        val day = (20_000L..20_010L).first { DailyMission.of(it, quiet).kind == MissionKind.LESSON }
        assertEquals(MissionKind.PRACTICE, DailyMission.of(day, quiet.copy(lessonsLeft = 0)).kind)
        val last = quiet.copy(lessonsLeft = 0, lessons = 1)
        assertEquals(1, DailyMission.of(day, last).done(last))
    }
}
