package br.com.mundomagia.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import java.util.UUID
import java.util.Locale

/** A local association, not proof of a cryptographic identity supplied by the wand.
 * No raw MAC, token or physical authorization is exported.
 */
internal data class WandBinding(val profileId:String,val modelScope:String)
internal class WandBindingVault(context:Context,namespace:String="wand_binding_private"){
    private val prefs=context.applicationContext.getSharedPreferences(namespace,Context.MODE_PRIVATE)
    private val alias="mundomagia.wand.binding."+namespace
    private fun key():SecretKey{
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        check(prefs.all.isEmpty()){"Chave do vínculo indisponível"}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).setDigests(KeyProperties.DIGEST_SHA256).build())
        }.generateKey()
    }
    private fun token(address:String):String{
        require(address.matches(Regex("(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}")))
        require(address.uppercase(Locale.ROOT)!="02:00:00:00:00:00")
        return Mac.getInstance("HmacSHA256").apply{init(key())}.doFinal(address.uppercase(Locale.ROOT).toByteArray(Charsets.UTF_8))
            .joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    private fun parse(raw:String):WandBinding{
        val parts=raw.split("|");require(parts.size==2&&parts.all{UUID.fromString(it).toString()==it})
        return WandBinding(parts[0],parts[1])
    }
    private fun entries():Map<String,WandBinding> = prefs.all.mapValues{(k,v)->
        require(k.matches(Regex("[0-9a-f]{64}")));parse(v as String)
    }.also{require(it.size<=100&&it.values.map{b->b.profileId}.distinct().size==it.size)}
    fun read(address:String):WandBinding?=synchronized(lock){entries()[token(address)]}
    fun bind(address:String,profile:String,verified:Boolean,active:()->Boolean):WandBinding?=synchronized(lock){
        if(!verified||!active())return@synchronized null
        require(UUID.fromString(profile).toString()==profile)
        val rows=entries();val id=token(address);val old=rows[id]
        if(old!=null)return@synchronized old.takeIf{it.profileId==profile&&active()}
        if(rows.size>=100||rows.values.any{it.profileId==profile}||!active())return@synchronized null
        val next=WandBinding(profile,UUID.randomUUID().toString())
        if(prefs.edit().putString(id,next.profileId+"|"+next.modelScope).commit())next else null
    }
    fun revoke(profile:String,verified:Boolean,active:()->Boolean):Boolean=synchronized(lock){
        if(!verified||!active())return@synchronized false
        val row=entries().entries.singleOrNull{it.value.profileId==profile}?:return@synchronized false
        active()&&prefs.edit().remove(row.key).commit()
    }
    companion object{private val lock=Any()}
}
