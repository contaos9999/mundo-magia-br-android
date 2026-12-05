package br.com.mundomagia.domain

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID

/** Versioned, pseudonymous transcript. Scores and outcome are never supplied by the peer. */
data class LanMatchProof(
    val hostNonce:String,val guestNonce:String,val firstKey:String,val secondKey:String,
    val moves:List<DuelMove>,val firstSignature:String,val secondSignature:String
){
    fun payload():String{
        require(UUID.fromString(hostNonce).toString()==hostNonce&&UUID.fromString(guestNonce).toString()==guestNonce&&hostNonce!=guestNonce)
        require(firstKey!=secondKey&&moves.size in 1..20)
        publicKey(firstKey);publicKey(secondKey)
        return listOf("MMB-RANK1",hostNonce,guestNonce,firstKey,secondKey,moves.joinToString(""){it.ordinal.toString()}).joinToString("|")
    }
    fun outcome():DuelOutcome?=runCatching{
        payload()
        val engine=VirtualDuel(hostNonce,firstKey,secondKey,0)
        moves.forEachIndexed{i,move->
            val at=i.toLong()
            check(engine.play(DuelEvent("turn-$i",hostNonce,engine.actor(),i,move,Source.SIMULATED,Context.GAME,at),at))
        }
        engine.state.outcome
    }.getOrNull()
    fun verified():Boolean=runCatching{
        val bytes=payload().toByteArray(Charsets.UTF_8)
        outcome()!=null&&verify(firstKey,bytes,firstSignature)&&verify(secondKey,bytes,secondSignature)
    }.getOrDefault(false)
    fun encode():String{
        check(verified());return payload()+"|"+firstSignature+"|"+secondSignature
    }
    companion object{
        fun bytesText(bytes:ByteArray)=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        private fun decode(value:String,min:Int,max:Int):ByteArray{
            require(value.length in 1..max*2&&value.matches(Regex("[A-Za-z0-9_-]+")))
            val b=Base64.getUrlDecoder().decode(value)
            require(b.size in min..max&&bytesText(b)==value);return b
        }
        fun publicKey(value:String):ECPublicKey{
            val der=decode(value,70,160)
            val key=KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der)) as ECPublicKey
            require(key.params.curve.field.fieldSize==256&&key.params.order.bitLength()==256&&key.encoded.contentEquals(der))
            return key
        }
        fun fingerprint(value:String)=bytesText(MessageDigest.getInstance("SHA-256").digest(publicKey(value).encoded))
        fun verify(key:String,payload:ByteArray,signature:String):Boolean=runCatching{
            Signature.getInstance("SHA256withECDSA").run{initVerify(publicKey(key));update(payload);verify(decode(signature,8,80))}
        }.getOrDefault(false)
        fun parse(value:String):LanMatchProof?=runCatching{
            require(value.length in 100..2048)
            val parts=value.split("|");require(parts.size==8&&parts[0]=="MMB-RANK1")
            require(parts[5].length in 1..20&&parts[5].all{it in '0'..'2'})
            LanMatchProof(parts[1],parts[2],parts[3],parts[4],parts[5].map{DuelMove.entries[it-'0']},parts[6],parts[7]).takeIf{it.verified()}
        }.getOrNull()
    }
}
