package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class CanonicalSpellPolicyTest {
    @Test fun everyCanonicalIdHasDistinctPresentationAndNoNewResidentialPrivilege(){
        val rows=CanonicalSpell62.records.map{assertNotNull(CanonicalSpellPolicy.find(it.spell.id))}
        assertEquals(62,rows.size)
        assertEquals(62,rows.map{it.virtualEffectKey}.distinct().size)
        assertTrue(rows.all{it.trainingAllowed&&it.visualFeedback.isNotBlank()})
        assertEquals(setOf("lumos","nox","accio"),CanonicalSpellPolicy.residentialIds)
        assertEquals(CanonicalSpellPolicy.residentialIds,SceneSpellPolicy.supported)
        for(id in CanonicalSpell62.retiredIds)assertNull(CanonicalSpellPolicy.find(id))
    }
    @Test fun restrictedFictionCanBeLearnedButCannotDispatchStoryOrResidentialEffects(){
        for(id in setOf("avada_kedavra","crucio","imperio","sectumsempra","reducto","bombarda_maxima","morsmorde","incarcerous","serpensortia")){
            val p=assertNotNull(CanonicalSpellPolicy.find(id))
            assertTrue(p.restrictedFiction&&p.trainingAllowed)
            assertFalse(p.storyEffectAllowed)
            assertEquals(CanonicalResidentialAction.NONE,p.residentialAction)
        }
    }
}
