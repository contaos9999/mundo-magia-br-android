package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class VirtualSpellInputTest{
    @Test fun gameAnswersAreBoundToProfileStepAndSingleUse(){
        fun gate()=VirtualSpellInput("a","quiz:0",setOf("lumos","nox"),1000,.95)
        assertNull(gate().accept("lumos",.94,1100,"a","quiz:0",true))
        assertNull(gate().accept("lumos",.99,1100,"b","quiz:0",true))
        assertNull(gate().accept("lumos",.99,1100,"a","quiz:1",true))
        assertNull(gate().accept("lumos",.99,1100,"a","quiz:0",false))
        assertNull(gate().accept("lumos",.99,13000,"a","quiz:0",true))
        val game=MiniGame(MiniGameKind.SPELL_QUIZ)
        val g=gate()
        assertTrue(game.submit(checkNotNull(g.accept("lumos",.99,1100,"a","quiz:0",true))))
        assertEquals(1,game.state.round)
        assertNull(g.accept("nox",.99,1200,"a","quiz:0",true))
        assertNull(gate().accept("accio",.99,1100,"a","quiz:0",true))
    }
    @Test fun adventureAcceptsExactCanonicalChoiceWithoutChoosingAlternateBranch(){
        val story=AdventureBook.stories.single{it.id=="observatory"}
        val run=AdventureRun(story)
        assertTrue(AdventureSpellChoices.options(run.node).isEmpty())
        run.choose(0)
        val options=AdventureSpellChoices.options(run.node)
        val gate=VirtualSpellInput("a",run.node.id,options.keys,1000,.85)
        run.choose(options.getValue(checkNotNull(gate.accept("lumos_maxima",.99,1100,"a",run.node.id,true))))
        run.choose(0)
        assertEquals("star",run.node.id)
        assertEquals(0,AdventureSpellChoices.options(run.node)["wingardium_leviosa"])
        assertNull(AdventureSpellChoices.options(run.node)["lumos_maxima"])
    }
}
