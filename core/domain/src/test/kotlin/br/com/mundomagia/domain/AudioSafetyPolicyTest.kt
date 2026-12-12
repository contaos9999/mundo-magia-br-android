package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class AudioSafetyPolicyTest {
    @Test fun everySupportedLimitCapsGainAndNeverRaisesRequestedTone(){
        assertEquals(35,AudioSafetyPolicy.DEFAULT_PERCENT)
        for(ceiling in 0..35) for(requested in 0..100){
            assertEquals(minOf(ceiling,requested),AudioSafetyPolicy.allowedPercent(ceiling,requested))
            assertEquals(minOf(ceiling,requested)/100f,AudioSafetyPolicy.gain(ceiling,requested))
        }
        assertEquals(20,AudioSafetyPolicy.allowedPercent(35,20))
        assertEquals(10,AudioSafetyPolicy.allowedPercent(10,20))
    }
    @Test fun invalidCeilingOrRequestFailsSilent(){
        for(ceiling in listOf(Int.MIN_VALUE,-1,36,100,Int.MAX_VALUE)) for(requested in 0..100)
            assertEquals(0f,AudioSafetyPolicy.gain(ceiling,requested))
        for(ceiling in 0..35) for(requested in listOf(Int.MIN_VALUE,-1,101,Int.MAX_VALUE))
            assertEquals(0f,AudioSafetyPolicy.gain(ceiling,requested))
        assertEquals(0f,AudioSafetyPolicy.gain(0))
    }
}
