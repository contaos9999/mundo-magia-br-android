package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.work.*
import br.com.mundomagia.domain.*
import org.json.JSONObject
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class ScheduledLight(val id:String,val plan:LightingSchedule,val secret:CharArray,val fingerprint:String)
internal class LightingScheduleVault(private val context:Context){
    companion object {
        private val mutex=Any()
        private const val ALIAS="mundomagia.lighting.schedule.v1"
        private const val WORK="mmb-lighting-schedule"
        // One occurrence at a time; a watcher belongs to its exact schedule ID.
        private var watcher:Pair<String,()->Unit>?=null
        private fun cancelWatcher(id:String?=null){
            val entry=watcher?:return
            if(id!=null&&id!=entry.first)return
            watcher=null
            runCatching{entry.second()}
        }
        fun boot(context:Context)=Settings.Global.getInt(context.contentResolver,Settings.Global.BOOT_COUNT,-1)
    }
    private val prefs=context.applicationContext.getSharedPreferences("lighting_schedule_v1",Context.MODE_PRIVATE)
    private fun key(create:Boolean):SecretKey{
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(ALIAS,null) as? SecretKey)?.let{return it}
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())}.generateKey()
    }
    private fun encode(value:ScheduledLight):String{
        val p=value.plan
        val plain=JSONObject().put("id",value.id).put("scene",ResidentialSceneStorage.encode(p.scene)).put("minute",p.minute).put("days",JSONArray(p.days.sorted())).put("wall",p.createdWall).put("mono",p.createdMono).put("boot",p.boot).put("secret",String(value.secret)).put("cert",value.fingerprint).toString().toByteArray(Charsets.UTF_8)
        try{val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));c.updateAAD(value.id.toByteArray());return Base64.encodeToString(c.iv+c.doFinal(plain),Base64.NO_WRAP)}finally{plain.fill(0)}
    }
    private fun decode(id:String,raw:String):ScheduledLight{
        val bytes=Base64.decode(raw,Base64.NO_WRAP);require(bytes.size in 29..16000)
        val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,bytes.copyOfRange(0,12)));c.updateAAD(id.toByteArray())
        val plain=c.doFinal(bytes,12,bytes.size-12)
        try{val j=JSONObject(plain.toString(Charsets.UTF_8));require(j.getString("id")==id);val days=j.getJSONArray("days")
            val p=LightingSchedule(ResidentialSceneStorage.decode(j.getString("scene")),j.getInt("minute"),(0 until days.length()).map{days.getInt(it)}.toSet(),j.getLong("wall"),j.getLong("mono"),j.getInt("boot"))
            require(p.valid());val token=j.getString("secret");require(token.isNotBlank()&&token.length<=2048&&token.none{it.isWhitespace()||it.isISOControl()})
            val cert=j.getString("cert");require(p.scene.provider!=SceneProvider.HUE||cert.matches(Regex("[0-9a-fA-F]{64}")))
            return ScheduledLight(id,p,token.toCharArray(),cert)
        }finally{plain.fill(0)}
    }
    private fun definitions():List<ResidentialScene>?=runCatching{
        val raw=context.getSharedPreferences("residential_scene_defs",Context.MODE_PRIVATE).getStringSet("definitions",emptySet()).orEmpty().toSet()
        require(raw.size<=20)
        raw.map(ResidentialSceneStorage::decode).sortedBy{it.name}.also{require(ResidentialDefinitions.valid(it))}
    }.getOrNull()
    fun status():String=synchronized(mutex){
        if(prefs.contains("id")&&!prefs.getBoolean("ready",false))"Registro incompleto ou anterior; nova autorização necessária."
        else prefs.getString("status","Nenhuma programação.")!!
    }
    fun generation():Long=synchronized(mutex){prefs.getLong("generation",0)}
    fun configured():Boolean=synchronized(mutex){prefs.contains("id")&&prefs.getBoolean("ready",false)}
    fun install(plan:LightingSchedule,secret:CharArray,cert:String,expectedGeneration:Long,authorized:()->Boolean):Boolean=synchronized(mutex){
        if(!authorized()||generation()!=expectedGeneration||expectedGeneration>Long.MAX_VALUE-2)return@synchronized false
        val definitions=definitions()?:return@synchronized false
        if(plan.scene !in definitions)return@synchronized false
        require(plan.valid()&&secret.isNotEmpty()&&secret.size<=2048&&secret.none{it.isWhitespace()||it.isISOControl()}&&(plan.scene.provider!=SceneProvider.HUE||cert.matches(Regex("[0-9a-fA-F]{64}"))))
        val id=UUID.randomUUID().toString();val record=ScheduledLight(id,plan,secret,cert)
        val encrypted=encode(record)
        if(!authorized()||generation()!=expectedGeneration)return@synchronized false
        if(!prefs.saved{clear();putLong("generation",expectedGeneration+1);putString("id",id);putString("encrypted",encrypted);putLong("claim",0);putBoolean("ready",false);putString("status","Registro pendente; nenhuma atuação autorizada.")})return@synchronized false
        cancelWatcher()
        try{
            check(authorized())
            val work=PeriodicWorkRequestBuilder<LightingScheduleWorker>(15,TimeUnit.MINUTES).setInputData(workDataOf("id" to id)).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK,ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,work).result.get(10,TimeUnit.SECONDS)
            check(authorized())
            check(prefs.saved{putBoolean("ready",true);putString("status","Autorização ativa por até sete dias.")})
            check(authorized())
            true
        }catch(_:Exception){
            // A worker from an incomplete registration must never retain a valid ID.
            check(prefs.saved{clear();putLong("generation",expectedGeneration+2);putString("status","Programação não confirmada; autorização removida.")})
            runCatching{WorkManager.getInstance(context).cancelUniqueWork(WORK)}
            false
        }
    }
    fun replaceSceneDefinitionsAuthorized(expected:List<ResidentialScene>,updated:List<ResidentialScene>,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,security:SecurityContext?):Boolean {
        if(security==null||!ResidentialDefinitions.permitsEdit(expected,updated,security.profileId))return false
        val bound=sceneEditTarget(expected,updated)
        return replaceSceneDefinitions(expected,updated){authority.decisionForContext(grant,ProtectedScope.SCENE_EDIT,bound,security)==PolicyDecision.ALLOW}
    }
    fun installAuthorized(plan:LightingSchedule,secret:CharArray,cert:String,expectedGeneration:Long,
        authority:ProtectedSessionAuthority,grant:ProtectedSessionAuthority.Grant?,security:SecurityContext?,active:()->Boolean):Boolean {
        if(security==null||!plan.scene.ownedBy(security.profileId))return false
        val bound=scheduleInstallTarget(plan,cert)
        return install(plan,secret,cert,expectedGeneration){active()&&authority.decisionForContext(grant,ProtectedScope.SCHEDULE_INSTALL,bound,security)==PolicyDecision.ALLOW}
    }
    fun replaceSceneDefinitions(expected: List<ResidentialScene>, updated: List<ResidentialScene>,authorized:()->Boolean={true}): Boolean =
        synchronized(mutex) {
            if(!authorized())return@synchronized false
            val definitionPrefs = context.getSharedPreferences("residential_scene_defs", Context.MODE_PRIVATE)
            val stored = definitions() ?: return@synchronized false
            if (stored != expected.sortedBy { it.name }) return@synchronized false
            val encoded = updated.map(ResidentialSceneStorage::encode).toSet()
            require(ResidentialDefinitions.valid(updated)&&encoded.size==updated.size)
            if(!authorized())return@synchronized false
            val original=definitionPrefs.getStringSet("definitions",null)?.toSet()
            revoke()
            if(!authorized())return@synchronized false
            if(!definitionPrefs.saved{putStringSet("definitions", encoded)})return@synchronized false
            if(authorized())true else{
                check(definitionPrefs.saved{if(original==null)remove("definitions")else putStringSet("definitions",original)})
                false
            }
        }

    fun read(id:String):ScheduledLight?=synchronized(mutex){
        if(!active(id))return@synchronized null
        val record=decode(id,prefs.getString("encrypted",null)?:return@synchronized null)
        if(record.plan.scene !in definitions().orEmpty()){
            record.secret.fill('\u0000')
            revoke(id,"Cena ausente ou inválida; programação revogada.")
            return@synchronized null
        }
        record
    }
    fun active(id:String)=synchronized(mutex){prefs.getString("id",null)==id&&prefs.getBoolean("ready",false)}

    /**
     * No transport enqueue can cross a committed schedule revocation or replacement.
     * Bind to the occurrence already claimed, never to a generic persisted token.
     * Only enqueue/cancel is permitted in the monitor, not TLS or response I/O.
     */
    fun occurrenceGate(id:String,due:Long,live:()->Boolean):RequestGate=object:RequestGate{
        private fun allowedLocked()=active(id)&&prefs.getLong("claim",0)==due&&due>0&&live()
        override fun allowed()=synchronized(mutex){allowedLocked()}
        override fun dispatch(enqueue:()->Boolean)=synchronized(mutex){allowedLocked()&&enqueue()}
        override fun watch(cancel:()->Unit):AutoCloseable?=synchronized(mutex){
            if(!allowedLocked()||watcher!=null)return@synchronized null
            val entry=id to cancel
            watcher=entry
            AutoCloseable{synchronized(mutex){if(watcher===entry)watcher=null}}
        }
    }

    fun claim(id:String,plan:LightingSchedule):Long?=synchronized(mutex){
        if(!active(id))return@synchronized null
        val record=read(id)?:return@synchronized null
        try{if(record.plan!=plan)return@synchronized null}finally{record.secret.fill('\u0000')}
        val due=plan.due(System.currentTimeMillis(),SystemClock.elapsedRealtime(),boot(context),prefs.getLong("claim",0))?:return@synchronized null
        if(!prefs.saved{putLong("claim",due);putString("status","Ocorrência reservada; estado ainda não confirmado.")})null else due
    }
    /** The hour marked by [profile] stays; one that belongs to another profile is cancelled.
     * A record that cannot be read now is left for the worker, which refuses it on its own. */
    fun keepOnlyFor(profile:String){
        val id=synchronized(mutex){prefs.getString("id",null)}?:return
        val record=runCatching{read(id)}.getOrNull()?:return
        record.secret.fill('\u0000')
        if(!record.plan.scene.ownedBy(profile))revoke(id)
    }
    fun report(id:String,message:String)=synchronized(mutex){if(active(id))prefs.saved{putString("status",message)}}
    fun revoke(id:String?=null,message:String="Programação revogada; comando em trânsito pode ter efeito.")=synchronized(mutex){
        if(id!=null&&prefs.getString("id",null)!=id)return@synchronized
        val next=generation()
        check(next<Long.MAX_VALUE)
        check(prefs.saved{clear();putLong("generation",next+1);putString("status",message)})
        cancelWatcher(id)
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }
}
internal fun sceneEditTarget(expected:List<ResidentialScene>,updated:List<ResidentialScene>):String =
    protectedActionTarget("scene-edit",expected.size.toString(),*expected.sortedBy{it.name}.map(ResidentialSceneStorage::encode).toTypedArray(),
        "updated",updated.size.toString(),*updated.sortedBy{it.name}.map(ResidentialSceneStorage::encode).toTypedArray())
internal fun scheduleInstallTarget(plan:LightingSchedule,cert:String):String =
    protectedActionTarget(ResidentialSceneStorage.encode(plan.scene),plan.minute.toString(),plan.days.sorted().joinToString(","),cert,
        plan.createdWall.toString(),plan.createdMono.toString(),plan.boot.toString())
class LightingScheduleWorker(context:Context,params:WorkerParameters):Worker(context,params){
    override fun doWork():Result{
        val id=inputData.getString("id")?:return Result.failure()
        val vault=LightingScheduleVault(applicationContext)
        val record=try{vault.read(id)}catch(_:Exception){runCatching{vault.revoke(id,"Programação inválida; autorização removida.")};null}?:return Result.success()
        try{
            val p=record.plan
            if(!p.live(System.currentTimeMillis(),SystemClock.elapsedRealtime(),LightingScheduleVault.boot(applicationContext))){vault.revoke(id,"Autorização expirada ou relógio/reinício detectado.");return Result.success()}
            val due=vault.claim(id,p)?:return Result.success()
            val started=SystemClock.elapsedRealtime()
            val active={ !isStopped&&vault.active(id)&&p.live(System.currentTimeMillis(),SystemClock.elapsedRealtime(),LightingScheduleVault.boot(applicationContext))&&
                System.currentTimeMillis()-due in 0 until 20*60000L&&p.scene.window.permits(System.currentTimeMillis())&&SystemClock.elapsedRealtime()-started in 0..59999 }
            val s=p.scene;val step=s.steps.single()
            val target=LightTarget.parse(when(s.provider){SceneProvider.HUE->LightProvider.PHILIPS_HUE;SceneProvider.MATTER_HA->LightProvider.MATTER_VIA_HOME_ASSISTANT;else->LightProvider.HOME_ASSISTANT},s.base,step.resource)?:return Result.failure()
            val gate=vault.occurrenceGate(id,due,active)
            val adapter=if(s.provider==SceneProvider.HUE)HueLightAdapter(record.secret,record.fingerprint,active,gate) else HaLightAdapter(record.secret,active,gate)
            val port=object:ResidentialPort{
                private fun bound()=gate.allowed()&&(s.provider!=SceneProvider.MATTER_HA||MatterRegistry.verify(target,record.secret,active,gate))
                override fun read(step:ResidentialStep)=if(bound())adapter.read(target) else null
                override fun write(step:ResidentialStep)=bound()&&adapter.set(target,step.on)
            }
            val result=ResidentialGrant(s,started).executeScheduledDelivery(ResidentialAdapterDelivery.forScene(s,port),SystemClock::elapsedRealtime,System::currentTimeMillis,active)
            val ok=result.remaining==0&&result.steps.singleOrNull()?.result?.result==HomeResult.CONFIRMED
            if(ok)vault.report(id,"Última ocorrência: estado confirmado.")
            else vault.revoke(id,"Ocorrência não confirmada; programação revogada, sem repetição.")
            return Result.success()
        }catch(_:Exception){runCatching{vault.revoke(id,"Falha; programação revogada, sem repetição.")};return Result.failure()}
        finally{record.secret.fill('\u0000')}
    }
}
