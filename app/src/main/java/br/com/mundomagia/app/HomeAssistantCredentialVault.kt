package br.com.mundomagia.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import br.com.mundomagia.domain.*
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Explicitly enrolled, endpoint- and profile-scoped HA credentials. No grant
 * or authorization is persisted. Never use a saved token on another origin or
 * entity, or retry with another credential after an uncertain command. */
internal class HomeAssistantCredentialVault(context:Context){
    private companion object { val lock=Any() }
    private val prefs=context.applicationContext.getSharedPreferences("ha_credentials_private_v1",Context.MODE_PRIVATE)
    private fun id(endpoint:HomeEndpoint,profile:String?)=
        protectedActionTarget("ha-credential-v1",profile.orEmpty(),endpoint.base,endpoint.entity)
    private fun alias(id:String)="mmb-ha-"+id
    private fun store()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    private fun key(id:String,create:Boolean):SecretKey{
        (store().getKey(alias(id),null) as? SecretKey)?.let{return it}
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias(id),KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun valid(secret:CharArray)=secret.size in 1..2048&&secret.all{it.code in 33..126}
    private fun encrypted(id:String,secret:CharArray):String{
        val bytes=ByteArray(secret.size){secret[it].code.toByte()}
        try{
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE,key(id,true));cipher.updateAAD(id.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(cipher.iv+cipher.doFinal(bytes),Base64.NO_WRAP)
        }finally{bytes.fill(0)}
    }
    fun saveAuthorized(endpoint:HomeEndpoint,secret:CharArray,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,security:SecurityContext?):Boolean=synchronized(lock){
        if(security==null||!valid(secret))return@synchronized false
        val scope=ProtectedScope.HOME_ASSISTANT_CREDENTIAL
        val target=haCredentialTarget(endpoint,true)
        if(!authority.beginOnceForContext(grant,scope,target,security))return@synchronized false
        val id=id(endpoint,security.profileId)
        val value=encrypted(id,secret)
        val edit=prefs.edit().putString(id,value)
        // Publish only while the central grant is live; disk I/O is not
        // performed under the central authority monitor.
        authority.dispatchForContext(grant,scope,target,security){edit.apply();true}
    }
    fun revokeAuthorized(endpoint:HomeEndpoint,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,security:SecurityContext?):Boolean=synchronized(lock){
        if(security==null)return@synchronized false
        val scope=ProtectedScope.HOME_ASSISTANT_CREDENTIAL
        val target=haCredentialTarget(endpoint,false)
        if(!authority.beginOnceForContext(grant,scope,target,security))return@synchronized false
        val id=id(endpoint,security.profileId)
        val edit=prefs.edit().remove(id)
        if(!authority.dispatchForContext(grant,scope,target,security){edit.apply();true})return@synchronized false
        // Remove the key as well, so an old ciphertext cannot be restored.
        store().deleteEntry(alias(id))
        !store().containsAlias(alias(id))
    }
    /** Says only that a key was saved for every device of the scene. The key itself is not read. */
    fun hasForScene(scene:ResidentialScene,profile:String?):Boolean=synchronized(lock){
        val endpoints=endpoints(scene)?:return@synchronized false
        endpoints.all{prefs.contains(id(it,profile))}
    }
    /** The key saved for the devices of an authorized scene. Different keys for the same scene are refused. */
    fun readForScene(scene:ResidentialScene,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,security:SecurityContext?):CharArray?=synchronized(lock){
        if(security==null||!scene.ownedBy(security.profileId))return@synchronized null
        val endpoints=endpoints(scene)?:return@synchronized null
        fun live()=authority.decisionForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,
            residentialExecutionTarget(scene,false,""),security)==PolicyDecision.ALLOW
        val keys=endpoints.map{decrypted(id(it,security.profileId),::live)}
        val first=keys.first()
        val same=first!=null&&keys.all{it!=null&&it.contentEquals(first)}
        keys.forEachIndexed{index,key->if(index>0||!same)key?.fill('\u0000')}
        if(same)first else null
    }
    private fun endpoints(scene:ResidentialScene):List<HomeEndpoint>?{
        if(!savedKeyFits(scene.provider))return null
        val found=scene.steps.mapNotNull{HomeEndpoint.parse(scene.base,it.resource)}
        return found.takeIf{it.isNotEmpty()&&it.size==scene.steps.size}
    }
    fun readForOperation(endpoint:HomeEndpoint,operation:HomeOperation,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,security:SecurityContext?):CharArray?=synchronized(lock){
        if(security==null)return@synchronized null
        val scope=if(operation==HomeOperation.READ)ProtectedScope.HOME_ASSISTANT_READ else ProtectedScope.HOME_ASSISTANT_POWER
        val target=protectedActionTarget(endpoint.base,endpoint.entity,operation.name)
        fun live()=authority.decisionForContext(grant,scope,target,security)==PolicyDecision.ALLOW
        decrypted(id(endpoint,security.profileId),::live)
    }
    private fun decrypted(id:String,live:()->Boolean):CharArray?{
        if(!live())return null
        val raw=prefs.getString(id,null)?:return null
        return runCatching{
            val bytes=Base64.decode(raw,Base64.NO_WRAP)
            require(bytes.size in 29..2076)
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(id,false),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
            cipher.updateAAD(id.toByteArray(Charsets.UTF_8))
            val plain=cipher.doFinal(bytes,12,bytes.size-12)
            try{
                require(plain.size in 1..2048&&plain.all{it.toInt() in 33..126})
                if(live())CharArray(plain.size){plain[it].toInt().toChar()}else null
            }finally{plain.fill(0)}
        }.getOrNull()
    }
}
/** Only the scenes that go through Home Assistant use the key saved in its panel. */
internal fun savedKeyFits(provider:SceneProvider)=
    provider==SceneProvider.HA||provider==SceneProvider.MATTER_HA||provider.platform!=null
internal fun haCredentialTarget(endpoint:HomeEndpoint,save:Boolean)=
    protectedActionTarget("ha-credential-management-v1",endpoint.base,endpoint.entity,save.toString())
