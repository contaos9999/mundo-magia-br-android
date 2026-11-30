package br.com.mundomagia.app
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import br.com.mundomagia.domain.*
import org.json.JSONObject
import org.json.JSONArray
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class PhysicalModelVault(context:Context,profile:String){
    private val id=UUID.fromString(profile).toString()
    private val prefs=context.applicationContext.getSharedPreferences("physical_model_"+id,Context.MODE_PRIVATE)
    private val alias="mundomagia.physical.model.v1"
    private fun key(create:Boolean):SecretKey{
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())}.generateKey()
    }
    private fun encode(m:PhysicalTemplateModel):String{
        val plain=JSONObject().put("version",m.version).put("templates",JSONObject().apply{m.templates.forEach{(g,f)->put(g.name,JSONArray(f.values))}}).toString().toByteArray()
        try{
            val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));c.updateAAD(id.toByteArray())
            return Base64.encodeToString(c.iv+c.doFinal(plain),Base64.NO_WRAP)
        }finally{plain.fill(0)}
    }
    private fun decode(value:String):PhysicalTemplateModel{
        val bytes=Base64.decode(value,Base64.NO_WRAP);require(bytes.size in 29..30000)
        val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,bytes.copyOfRange(0,12)));c.updateAAD(id.toByteArray())
        val plain=c.doFinal(bytes,12,bytes.size-12)
        try{
            val json=JSONObject(plain.toString(Charsets.UTF_8));val rows=json.getJSONObject("templates")
            return PhysicalTemplateModel(json.getInt("version"),LabGesture.entries.associateWith{g->val arr=rows.getJSONArray(g.name);require(arr.length()==96);ImuFeature((0..95).map{arr.getDouble(it)})})
        }finally{plain.fill(0)}
    }
    fun read():PhysicalTemplateModel?=prefs.getString("active",null)?.let(::decode)
    fun save(m:PhysicalTemplateModel):Boolean{
        val current=read();require(m.version==(current?.version?:0)+1)
        return prefs.edit().putString("previous",prefs.getString("active",null)).putString("active",encode(m)).commit()
    }
    fun rollback()=prefs.edit().putString("active",prefs.getString("previous",null)).remove("previous").commit()
}
