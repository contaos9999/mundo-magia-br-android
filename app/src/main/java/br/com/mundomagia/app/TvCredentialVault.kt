package br.com.mundomagia.app
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import br.com.mundomagia.domain.*
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Credentials are local, bound to brand/IP/certificate and never included in app backups. */
class TvCredentialVault(context:Context){
    private companion object { val processLock=Any() }
    private val prefs=context.applicationContext.getSharedPreferences("tv_pairing_private",Context.MODE_PRIVATE)
    private fun id(e:NativeTvEndpoint)=MessageDigest.getInstance("SHA-256").digest((e.brand.name+"|"+e.ip+"|"+e.fingerprint).toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun alias(e:NativeTvEndpoint)="mmb-tv-lg-"+id(e)
    private fun store()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    private fun key(e:NativeTvEndpoint,create:Boolean):SecretKey{
        (store().getKey(alias(e),null) as? SecretKey)?.let{return it}
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias(e),KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun generation(e:NativeTvEndpoint)=synchronized(processLock){prefs.getLong(id(e)+".generation",0)}
    fun read(e:NativeTvEndpoint,authorized:Boolean):CharArray?=readWhileAuthorized(e){authorized}
    internal fun readWhileAuthorized(e:NativeTvEndpoint,active:()->Boolean):CharArray?=synchronized(processLock){
        if(!active()||e.brand!=NativeTvBrand.LG_WEBOS)return@synchronized null
        val value=prefs.getString(id(e),null)?:return@synchronized null
        val bytes=Base64.decode(value,Base64.NO_WRAP);require(bytes.size in 29..1052)
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,key(e,false),GCMParameterSpec(128,bytes.copyOfRange(0,12)));c.updateAAD(id(e).toByteArray())
        val plain=c.doFinal(bytes,12,bytes.size-12)
        try{
            require(plain.size in 1..256&&plain.all{it.toInt() in 33..126})
            if(!active())null else CharArray(plain.size){plain[it].toInt().toChar()}
        }finally{plain.fill(0)}
    }
    private fun valid(v:CharArray)=v.size in 1..256&&v.all{it.code in 33..126}
    private fun encrypted(e:NativeTvEndpoint,value:CharArray):String{
        val plain=ByteArray(value.size){value[it].code.toByte()}
        try{
            val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(e,true));c.updateAAD(id(e).toByteArray())
            return Base64.encodeToString(c.iv+c.doFinal(plain),Base64.NO_WRAP)
        }finally{plain.fill(0)}
    }
    // Retained for the local vault contract tests. Production pairing uses the
    // central dispatch gate below, not a snapshot Boolean of authorization.
    internal fun save(e:NativeTvEndpoint,value:CharArray,authorized:Boolean,expectedGeneration:Long):Boolean=synchronized(processLock){
        if(!authorized||e.brand!=NativeTvBrand.LG_WEBOS||!valid(value)||generation(e)!=expectedGeneration)return@synchronized false
        prefs.edit().putString(id(e),encrypted(e,value)).commit()
    }
    /**
     * Prepare ciphertext outside the authority monitor. Publish the already
     * prepared preference edit under the same central dispatch boundary as
     * revocation. apply() publishes to process memory and schedules persistence;
     * it does not wait for durable disk I/O. A publication accepted before
     * revocation is not rolled back by a later session stop.
     */
    internal fun saveWithDispatch(e:NativeTvEndpoint,value:CharArray,expectedGeneration:Long,
        active:()->Boolean,dispatch:(()->Boolean)->Boolean):Boolean=synchronized(processLock){
        if(!active()||e.brand!=NativeTvBrand.LG_WEBOS||!valid(value)||generation(e)!=expectedGeneration)return@synchronized false
        val cipher=encrypted(e,value)
        val edit=prefs.edit().putString(id(e),cipher)
        if(!active())return@synchronized false
        dispatch{
            if(!active())false else {edit.apply();true}
        }
    }
    fun revoke(e:NativeTvEndpoint,authorized:Boolean):Boolean=synchronized(processLock){
        if(!authorized||e.brand!=NativeTvBrand.LG_WEBOS)return@synchronized false
        val current=generation(e)
        if(current==Long.MAX_VALUE)return@synchronized false
        if(!prefs.edit().remove(id(e)).putLong(id(e)+".generation",current+1).commit())return@synchronized false
        store().deleteEntry(alias(e));!store().containsAlias(alias(e))
    }
}
