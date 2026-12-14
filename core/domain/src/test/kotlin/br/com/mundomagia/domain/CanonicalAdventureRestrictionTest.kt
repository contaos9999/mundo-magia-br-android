package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class CanonicalAdventureRestrictionTest {
    @Test fun restrictedSpellCannotAdvanceAdventureByButtonOrGesture(){
        val story=AdventureStory("fixture","Fixture","start",listOf(
            AdventureNode("start","Escolha",listOf(
                AdventureChoice("Avada Kedavra","end","efeito"),
                AdventureChoice("Lumos","end","luz"))),
            AdventureNode("end","Fim",emptyList(),true)))
        val run=AdventureRun(story)
        assertEquals(mapOf("lumos" to 1),AdventureSpellChoices.options(run.node))
        assertEquals("Este encantamento está disponível apenas para identificação e estudo.",run.choose(0))
        assertEquals("start",run.node.id)
        assertEquals("luz",run.choose(1));assertTrue(run.node.complete)
    }
}
