package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class HouseCeremonyTest {
    private val houses = setOf("gryffindor", "hufflepuff", "ravenclaw", "slytherin")

    @Test fun everyQuestionOffersEveryHouseOnceAndNeverInTheSamePlace() {
        for (question in HouseCeremony.questions) {
            assertEquals(houses, question.answers.map { it.house }.toSet())
            assertEquals(houses.size, question.answers.map { it.text }.toSet().size)
        }
        for (house in houses) {
            val places = HouseCeremony.questions.map { q -> q.answers.indexOfFirst { it.house == house } }
            assertEquals(places.size, places.toSet().size, house)
            assertTrue(HouseCeremony.line(house).isNotBlank())
        }
    }

    @Test fun everyPossibleCeremonyEndsInTheHouseNamedMostTimes() {
        val seen = mutableMapOf<String, Int>()
        for (a in houses) for (b in houses) for (c in houses) {
            val answers = listOf(a, b, c)
            val house = assertNotNull(HouseCeremony.house(answers))
            val times = answers.count { it == house }
            assertTrue(answers.all { other -> answers.count { it == other } <= times })
            if (times == 1) assertEquals(c, house)
            seen.merge(house, 1, Int::plus)
        }
        // No house is favoured.
        assertEquals(houses.associateWith { 16 }, seen)
    }

    @Test fun anIncompleteOrUnknownAnswerShowsNoHouse() {
        assertNull(HouseCeremony.house(emptyList()))
        assertNull(HouseCeremony.house(listOf("ravenclaw", "ravenclaw")))
        assertNull(HouseCeremony.house(listOf("ravenclaw", "ravenclaw", "")))
    }
}
