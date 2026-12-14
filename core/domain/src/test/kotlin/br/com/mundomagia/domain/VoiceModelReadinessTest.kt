package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class VoiceModelReadinessTest {
    @Test fun exactInstalledBrazilianPortugueseIsRequired(){
        fun state(installed:List<String> = emptyList(),pending:List<String> = emptyList(),available:List<String> = emptyList())=
            VoiceModelReadiness.classify(installed,pending,available)
        assertEquals(VoiceModelState.INSTALLED,state(listOf("en-US","pt-BR")))
        assertEquals(VoiceModelState.INSTALLED,state(listOf("PT-br"),listOf("pt-BR")))
        assertEquals(VoiceModelState.PENDING,state(pending=listOf("pt-BR"),available=listOf("pt-BR")))
        assertEquals(VoiceModelState.AVAILABLE,state(available=listOf("pt-BR")))
        assertEquals(VoiceModelState.UNCONFIRMED,state())
        assertEquals(VoiceModelState.UNCONFIRMED,state(listOf("pt","pt-PT","en-US")))
        assertEquals(VoiceModelState.UNCONFIRMED,state(listOf("pt-BR-other","pt_BR","pt-BR ")))
        assertEquals(VoiceModelState.PENDING,state(listOf("pt-PT"),listOf("pt-BR")))
        assertEquals(VoiceModelState.AVAILABLE,state(listOf("pt"),available=listOf("pt-BR")))
        assertEquals(VoiceModelState.UNCONFIRMED,state(available=listOf("pt-PT")))
    }
}
