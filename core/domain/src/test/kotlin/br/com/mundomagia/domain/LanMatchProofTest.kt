package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.UUID

class LanMatchProofTest{
    private fun key()=KeyPairGenerator.getInstance("EC").apply{initialize(ECGenParameterSpec("secp256r1"))}.generateKeyPair()
    private fun sign(key:KeyPair,proof:LanMatchProof)=LanMatchProof.bytesText(Signature.getInstance("SHA256withECDSA").run{
        initSign(key.private);update(proof.payload().toByteArray(Charsets.UTF_8));sign()
    })
    @Test fun derivesOutcomeAndRejectsAlteredTranscriptIdentityAndIncompleteGame(){
        val a=key();val b=key();val c=key()
        val raw=LanMatchProof(UUID.randomUUID().toString(),UUID.randomUUID().toString(),
            LanMatchProof.bytesText(a.public.encoded),LanMatchProof.bytesText(b.public.encoded),List(9){DuelMove.ATTACK},"","")
        val signed=raw.copy(firstSignature=sign(a,raw),secondSignature=sign(b,raw))
        assertEquals(DuelOutcome.FIRST_WINS,signed.outcome());assertTrue(signed.verified())
        assertEquals(signed,LanMatchProof.parse(signed.encode()))
        assertFalse(signed.copy(moves=List(9){DuelMove.REST}).verified())
        assertFalse(signed.copy(guestNonce=UUID.randomUUID().toString()).verified())
        assertFalse(signed.copy(secondSignature=sign(c,raw)).verified())
        assertFalse(signed.copy(moves=List(8){DuelMove.ATTACK}).verified())
        assertFalse(signed.copy(moves=List(10){DuelMove.ATTACK}).verified())
        assertNull(LanMatchProof.parse(signed.encode().replace("MMB-RANK1","MMB-RANK0")))
    }
}
