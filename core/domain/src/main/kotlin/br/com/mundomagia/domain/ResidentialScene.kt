package br.com.mundomagia.domain

import java.net.URI

enum class SceneProvider(val platform:String?=null) { HA, MATTER_HA("matter"), HUE, SAMSUNG_HA("samsungtv"), LG_WEBOS_HA("webostv"), ANDROID_TV_HA("androidtv_remote"), INDEPENDENT_MATTER, NATIVE_MATTER }
data class ResidentialStep(val resource:String,val on:Boolean)
data class ResidentialScene(val name:String,val provider:SceneProvider,val base:String,val steps:List<ResidentialStep>,val window:SceneWindow,val spellId:String?=null) {
    // An entity may refer to the TV that was displaying the duel even after
    // navigation closes its display grant. Fail conservatively for every TV
    // shutdown, rather than infer physical identity from unrelated transports.
    fun requiresTvShutdownConfirmation():Boolean=steps.any{!it.on&&
        (it.resource.startsWith("media_player.")||provider in setOf(SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA))}
    fun valid():Boolean {
        if(name.isBlank()||name.length>40||name.any{it.isISOControl()}||steps.size !in 1..6||steps.map{it.resource}.distinct().size!=steps.size)return false
        if(spellId!=null&&!SceneSpellPolicy.allowed(this,spellId))return false
        return steps.all { s -> when(provider) {
            SceneProvider.HA -> HomeEndpoint.parse(base,s.resource)?.let{it.base==base&&it.entity==s.resource}==true
            SceneProvider.MATTER_HA -> LightTarget.parse(LightProvider.MATTER_VIA_HOME_ASSISTANT,base,s.resource)?.let{it.base==base&&it.resource==s.resource}==true
            SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA -> HomeEndpoint.parse(base,s.resource)?.let{it.base==base&&it.entity==s.resource&&it.domain=="media_player"}==true
            SceneProvider.INDEPENDENT_MATTER -> IndependentMatterEndpoint.valid(base, s.resource)
            SceneProvider.NATIVE_MATTER -> NativeMatterSceneTarget.parse(base,s.resource)!=null
            SceneProvider.HUE -> LightTarget.parse(LightProvider.PHILIPS_HUE,base,s.resource)?.let{it.base==base&&it.resource==s.resource}==true
        } }
    }
}
object IndependentMatterEndpoint {
    fun valid(origin: String, id: String): Boolean = runCatching {
        val uri = URI(origin)
        uri.scheme == "https" && uri.host != null && uri.userInfo == null &&
            uri.rawPath.orEmpty().isEmpty() && uri.rawQuery == null && uri.rawFragment == null &&
            uri.port in setOf(-1, 443, 8443) && id.matches(Regex("[a-z0-9_-]{1,32}"))
    }.getOrDefault(false)
}
/** Derive the grant from the actual immutable operation, not a caller's opaque target. */
fun residentialExecutionTarget(scene:ResidentialScene,voice:Boolean,certificate:String):String =
    protectedActionTarget("residential-execution-v1",scene.name,scene.provider.name,scene.base,
        scene.window.startMinute.toString(),scene.window.endMinute.toString(),scene.window.zone,
        scene.spellId.orEmpty(),voice.toString(),certificate.lowercase(),scene.steps.size.toString(),
        *scene.steps.flatMap{listOf(it.resource,it.on.toString())}.toTypedArray())

data class SceneStepResult(val step:ResidentialStep,val result:HomeObservation)
data class SceneExecution(val steps:List<SceneStepResult>,val remaining:Int)
interface ResidentialPort {
    fun read(step:ResidentialStep):Boolean?
    fun write(step:ResidentialStep):Boolean
}
/** A one-shot in-memory grant. Never serialized, scheduled in background or restored on restart. */
class ResidentialGrant(scene:ResidentialScene,private val start:Long) {
    private val scene=scene.copy(steps=scene.steps.toList())
    private var consumed=false
    /** Interactive scene consumer: bind every step and readback to the original
     * grant and versioned context; the scheduled path has a separate durable gate. */
    @Synchronized fun executeAuthorized(pin:Boolean,confirmed:Boolean,port:ResidentialPort,
        monotonic:()->Long,wall:()->Long,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,voice:Boolean,certificate:String,context:SecurityContext?,
        tvShutdownConfirmed:Boolean=false,active:()->Boolean):SceneExecution {
        val target=residentialExecutionTarget(scene,voice,certificate)
        if(consumed||!pin||!confirmed||(scene.requiresTvShutdownConfirmation()&&!tvShutdownConfirmed)||!scene.valid()||!active()||
            !authority.beginOnceForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,target,context))
            return SceneExecution(emptyList(),scene.steps.size)
        return execute(pin,confirmed,port,monotonic,wall){
            active()&&authority.decisionForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,target,context)==PolicyDecision.ALLOW
        }
    }

    @Synchronized fun execute(pin:Boolean,confirmed:Boolean,port:ResidentialPort,monotonic:()->Long,wall:()->Long,active:()->Boolean):SceneExecution {
        if(consumed)return SceneExecution(emptyList(),scene.steps.size)
        consumed=true
        val results=mutableListOf<SceneStepResult>()
        fun permitted():Boolean {
            val now=monotonic()
            return pin&&confirmed&&scene.valid()&&active()&&now>=start&&now-start<60000&&scene.window.permits(wall())
        }
        for(step in scene.steps){
            if(!permitted())break
            val before=runCatching{port.read(step)}.getOrNull()
            if(!permitted())break
            if(before==null){results+=SceneStepResult(step,HomeObservation(HomeResult.UNAVAILABLE,null));break}
            if(before==step.on){results+=SceneStepResult(step,HomeObservation(HomeResult.CONFIRMED,if(before)"on" else "off"));continue}
            val sent=runCatching{port.write(step)}.getOrDefault(false)
            val observed=if(sent&&permitted())runCatching{port.read(step)}.getOrNull() else null
            val outcome=if(observed==step.on&&permitted())HomeResult.CONFIRMED else HomeResult.REQUESTED_UNCONFIRMED
            results+=SceneStepResult(step,HomeObservation(outcome,observed?.let{if(it)"on" else "off"}))
            if(outcome!=HomeResult.CONFIRMED)break
        }
        return SceneExecution(results,scene.steps.size-results.size)
    }
}
