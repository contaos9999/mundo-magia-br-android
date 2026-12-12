package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class EssentialContractsTest {
    @Test fun speechPromptRejectsUnavailableOldFutureAndTamperedEditorialDelivery(){
        val spell=checkNotNull(SpellBook.byId("lumos"))
        for(prompt in listOf(NarrationContent.spellPrompt(spell),NarrationContent.guidePrompt(spell))){
            assertEquals(prompt.text,prompt.acceptedText())
            for(bad in listOf(prompt.copy(schemaVersion=0),prompt.copy(schemaVersion=-1),
                prompt.copy(schemaVersion=SpeechPrompt.VERSION+1),prompt.copy(contentId="unknown:lumos"),
                prompt.copy(contentId="spell:unknown"),prompt.copy(text="Texto adulterado"))){
                assertNull(bad.acceptedText())
            }
        }
    }
    @Test fun actualCataloguePracticeRefusesUnsupportedAndMissingCatalogueDelivery(){
        val current=assertNotNull(CatalogueGuides.deliver("lumos"))
        for(bad in listOf(null,current.copy(schemaVersion=1),current.copy(schemaVersion=0),
            current.copy(schemaVersion=SpellBook.schemaVersion+1),current.copy(guideVersion=0),
            current.copy(steps=listOf(LabGesture.DOWN)),current.copy(spell=current.spell.copy(meaning="Incorreto")),
            CatalogueGuides.deliver("nox"))){
            assertNull(CataloguePractice.open(bad,"lumos","p",1000,CatalogueInput.TRACE))
        }
        val practice=assertNotNull(CataloguePractice.open(current,"lumos","p",1000,CatalogueInput.TRACE))
        assertEquals(CataloguePracticeResult.COMPLETED,practice.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"p",2000),2000,.85))
        assertEquals(listOf(LabGesture.UP),practice.completedTrace("p"))
        assertNull(CatalogueGuides.deliver("inexistente"))
    }
    @Test fun actualGestureEventConsumerRejectsSchemaOriginStalenessAndReplay(){
        val authority=ProtectedSessionAuthority{2000L}.apply{bindProfile("p")}
        val security=authority.securityContext()
        val session=assertNotNull(GestureSpellSession.official(authority,security,Source.SIMULATED,1000,.85,setOf("lumos")))
        assertTrue(session.trace(TrajectoryRecognizer.fixture(LabGesture.UP,"p",2000),2000))
        val event=assertNotNull(session.finishLocalEvent(2000))
        val consumer=LocalTrainingSpellConsumer(session.localEventSessionId,"p",setOf("lumos"),security,authority)
        for(bad in listOf(null,event.copy(envelope=event.envelope.copy(schemaVersion=0)),
            event.copy(envelope=event.envelope.copy(schemaVersion=-1)),event.copy(envelope=event.envelope.copy(schemaVersion=2)),
            event.copy(envelope=event.envelope.copy(source=Source.REAL)),
            event.copy(envelope=event.envelope.copy(profileId="other")),
            event.copy(envelope=event.envelope.copy(sessionId="other")),
            event.copy(envelope=event.envelope.copy(monotonicTimeMs=8000)),
            event.copy(generation=security.generation-1),event.copy(spellId="nox"))){
            assertNull(consumer.consume(bad,2000))
        }
        assertNull(consumer.consume(event,8000))
        assertEquals("lumos",consumer.consume(event,2000))
        assertNull(consumer.consume(event,2000));assertNull(session.finishLocalEvent(2000))
        val unused=LocalTrainingSpellConsumer(session.localEventSessionId,"p",setOf("lumos"),security,authority)
        authority.revokeAll()
        assertNull(unused.consume(event,2000))
    }
}
