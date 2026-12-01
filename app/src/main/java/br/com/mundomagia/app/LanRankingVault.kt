package br.com.mundomagia.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import br.com.mundomagia.domain.*
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.UUID

internal data class LanPeerScore(val peer:String,val matches:Int,val points:Int,val peerPoints:Int)

/** Private per-profile ledger. No profile name, device address, PIN or key leaves the device. */
internal class LanRankingVault(context:Context,profileId:String){
    private val id=UUID.fromString(profileId).toString().also{require(it==profileId)}
    private val alias="mundomagia.lan.rank."+id
    private val prefs=context.applicationContext.getSharedPreferences("lan_rank_"+id,Context.MODE_PRIVATE)
    private fun entry(create:Boolean):KeyStore.PrivateKeyEntry{
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getEntry(alias,null) as? KeyStore.PrivateKeyEntry)?.let{return it}
        check(create&&prefs.all.isEmpty()){"Identidade do ranking indisponível"}
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore").apply{
            initialize(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256).build())
        }.generateKeyPair()
        return ks.getEntry(alias,null) as KeyStore.PrivateKeyEntry
    }
    fun publicKey():String=synchronized(lock){LanMatchProof.bytesText(entry(true).certificate.publicKey.encoded)}
    fun sign(proof:LanMatchProof,active:()->Boolean):String=synchronized(lock){
        check(active()&&proof.outcome()!=null)
        val identity=entry(false)
        val own=LanMatchProof.bytesText(identity.certificate.publicKey.encoded)
        check(own==proof.firstKey||own==proof.secondKey)
        LanMatchProof.bytesText(Signature.getInstance("SHA256withECDSA").run{
            initSign(identity.privateKey);update(proof.payload().toByteArray(Charsets.UTF_8));check(active());sign()
        })
    }
    fun signChallenge(hostNonce:String,guestNonce:String,firstKey:String,secondKey:String,role:Int,active:()->Boolean):String=synchronized(lock){
        check(active())
        val identity=entry(false)
        val own=LanMatchProof.bytesText(identity.certificate.publicKey.encoded)
        check(own==(if(role==0)firstKey else secondKey))
        val challenge=sessionChallenge(hostNonce,guestNonce,firstKey,secondKey,role)
        LanMatchProof.bytesText(Signature.getInstance("SHA256withECDSA").run{
            initSign(identity.privateKey);update(challenge);check(active());sign()
        })
    }
    private fun rows(own:String):List<LanMatchProof>{
        val records=prefs.getStringSet("receipts",emptySet())?:error("Ranking indisponível")
        require(records.size<=MAX)
        return records.map{raw->
            val proof=checkNotNull(LanMatchProof.parse(raw))
            require(own==proof.firstKey||own==proof.secondKey);proof
        }.also{require(it.map{r->r.hostNonce}.distinct().size==it.size)}
    }
    fun record(proof:LanMatchProof,active:()->Boolean):Boolean=synchronized(lock){
        if(!active()||!proof.verified())return@synchronized false
        val own=LanMatchProof.bytesText(entry(false).certificate.publicKey.encoded)
        if(own!=proof.firstKey&&own!=proof.secondKey)return@synchronized false
        val current=rows(own);val old=current.singleOrNull{it.hostNonce==proof.hostNonce}
        // ECDSA signatures may differ for the same payload; duplicates never add points.
        if(old!=null)return@synchronized active()&&old.payload()==proof.payload()
        if(current.size>=MAX||!active())return@synchronized false
        prefs.edit().putStringSet("receipts",(current.map{it.encode()}+proof.encode()).toSet()).commit()
    }
    private fun pair(proof:LanMatchProof,own:String,peer:String)=
        (proof.firstKey==own&&proof.secondKey==peer)||(proof.secondKey==own&&proof.firstKey==peer)
    fun exportFor(peer:String,active:()->Boolean):List<String> = synchronized(lock){
        check(active());LanMatchProof.publicKey(peer)
        val own=LanMatchProof.bytesText(entry(false).certificate.publicKey.encoded)
        require(peer!=own)
        rows(own).filter{pair(it,own,peer)}.sortedBy{it.hostNonce}.map{it.encode()}.also{check(active())}
    }
    /** Commit only the whole validated batch. Nothing from unrelated peers is accepted. */
    fun mergeFrom(peer:String,encoded:List<String>,active:()->Boolean):Boolean=synchronized(lock){
        if(!active()||encoded.size>MAX)return@synchronized false
        val own=LanMatchProof.bytesText(entry(false).certificate.publicKey.encoded)
        if(peer==own)return@synchronized false
        LanMatchProof.publicKey(peer)
        val merged=rows(own).associateBy{it.hostNonce}.toMutableMap()
        val incoming=mutableSetOf<String>()
        for(raw in encoded){
            if(!active())return@synchronized false
            val proof=LanMatchProof.parse(raw)?:return@synchronized false
            if(!pair(proof,own,peer)||!incoming.add(proof.hostNonce))return@synchronized false
            val old=merged[proof.hostNonce]
            if(old!=null&&old.payload()!=proof.payload())return@synchronized false
            if(old==null)merged[proof.hostNonce]=proof
        }
        if(merged.size>MAX||!active())return@synchronized false
        if(encoded.isEmpty())return@synchronized true
        val all=merged.values.map{it.encode()}.toSet()
        if(!active())return@synchronized false
        prefs.edit().putStringSet("receipts",all).commit()
    }
    fun standings():List<LanPeerScore> =synchronized(lock){
        if(prefs.all.isEmpty())return@synchronized emptyList()
        val own=LanMatchProof.bytesText(entry(false).certificate.publicKey.encoded)
        val grouped=rows(own).groupBy{if(it.firstKey==own)it.secondKey else it.firstKey}
        grouped.map{(peer,games)->
            var mine=0;var theirs=0
            for(g in games){
                val result=checkNotNull(g.outcome())
                when{
                    result==DuelOutcome.DRAW->{mine++;theirs++}
                    (result==DuelOutcome.FIRST_WINS)==(g.firstKey==own)->mine+=3
                    else->theirs+=3
                }
            }
            LanPeerScore(LanMatchProof.fingerprint(peer),games.size,mine,theirs)
        }.sortedWith(compareByDescending<LanPeerScore>{it.points}.thenBy{it.peer})
    }
    companion object{
        internal const val MAX=500
        private val lock=Any()
        fun sessionChallenge(hostNonce:String,guestNonce:String,firstKey:String,secondKey:String,role:Int):ByteArray{
            require(role in 0..1&&hostNonce!=guestNonce&&firstKey!=secondKey)
            require(UUID.fromString(hostNonce).toString()==hostNonce&&UUID.fromString(guestNonce).toString()==guestNonce)
            LanMatchProof.publicKey(firstKey);LanMatchProof.publicKey(secondKey)
            return listOf("MMB-LAN-AUTH1",hostNonce,guestNonce,firstKey,secondKey,role.toString()).joinToString("|").toByteArray(Charsets.UTF_8)
        }
    }
}
