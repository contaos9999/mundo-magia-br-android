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
    @Synchronized fun generation(e:NativeTvEndpoint)=prefs.getLong(id(e)+".generation",0)
    @Synchronized fun read(e:NativeTvEndpoint,authorized:Boolean):CharArray?{
        if(!authorized||e.brand!=NativeTvBrand.LG_WEBOS)return null
        val value=prefs.getString(id(e),null)?:return null
        val bytes=Base64.decode(value,Base64.NO_WRAP);require(bytes.size in 29..1052)
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,key(e,false),GCMParameterSpec(128,bytes.copyOfRange(0,12)));c.updateAAD(id(e).toByteArray())
        val plain=c.doFinal(bytes,12,bytes.size-12)
        return try{plain.toString(Charsets.UTF_8).toCharArray().also{require(valid(it))}}finally{plain.fill(0)}
    }
    private fun valid(v:CharArray)=v.size in 1..256&&v.all{it.code in 33..126}
    @Synchronized fun save(e:NativeTvEndpoint,value:CharArray,authorized:Boolean,expectedGeneration:Long):Boolean{
        if(!authorized||e.brand!=NativeTvBrand.LG_WEBOS||!valid(value)||generation(e)!=expectedGeneration)return false
        val plain=String(value).toByteArray()
        try{
            val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(e,true));c.updateAAD(id(e).toByteArray())
            return prefs.edit().putString(id(e),Base64.encodeToString(c.iv+c.doFinal(plain),Base64.NO_WRAP)).commit()
        }finally{plain.fill(0)}
    }
    @Synchronized fun revoke(e:NativeTvEndpoint,authorized:Boolean):Boolean{
        if(!authorized||e.brand!=NativeTvBrand.LG_WEBOS)return false
        val current=generation(e)
        if(current==Long.MAX_VALUE)return false
        if(!prefs.edit().remove(id(e)).putLong(id(e)+".generation",current+1).commit())return false
        store().deleteEntry(alias(e));return !store().containsAlias(alias(e))
    }
}
