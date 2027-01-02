package br.com.mundomagia.domain

import java.net.URI

enum class SceneProvider(val platform:String?=null) { HA, MATTER_HA("matter"), HUE, SAMSUNG_HA("samsungtv"), LG_WEBOS_HA("webostv"), ANDROID_TV_HA("androidtv_remote"), INDEPENDENT_MATTER, NATIVE_MATTER }
data class ResidentialStep(val resource:String,val on:Boolean)
data class ResidentialScene(val name:String,val provider:SceneProvider,val base:String,val steps:List<ResidentialStep>,val window:SceneWindow,val spellId:String?=null,
    val definitionId:String?=null,val revision:Int=0,val ownerProfileId:String?=null) {
    /** Legacy definitions belong to the local parent context. An unversioned
     * test/one-shot value is never silently adopted by a selected profile. */
    fun ownedBy(profile:String?)=ownerProfileId==profile
    fun identified()=definitionId!=null
    private fun canonicalUuid(value:String)=runCatching{java.util.UUID.fromString(value).toString()==value}.getOrDefault(false)
    // An entity may refer to the TV that was displaying the duel even after
    // navigation closes its display grant. Fail conservatively for every TV
    // shutdown, rather than infer physical identity from unrelated transports.
    fun requiresTvShutdownConfirmation():Boolean=steps.any{!it.on&&
        (it.resource.startsWith("media_player.")||provider in setOf(SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA))}
    fun valid():Boolean {
        if(definitionId==null){if(revision!=0||ownerProfileId!=null)return false}
        else if(!canonicalUuid(definitionId)||revision<1||ownerProfileId?.let{!canonicalUuid(it)}==true)return false
        if(name.isBlank()||name.length>40||name.any{it.isISOControl()}||steps.size !in 1..6||steps.map{it.resource}.distinct().size!=steps.size)return false
        if(spellId!=null&&!(if(PersonalResidentialAssociation.isReference(spellId))PersonalResidentialAssociation.definitionAllowed(this) else SceneSpellPolicy.allowed(this,spellId)))return false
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
/** Validation of the complete replacement; unchanged foreign records must be
 * carried through exactly. This also rejects revision rollback and ID reuse. */
object ResidentialDefinitions {
    fun valid(rows:List<ResidentialScene>):Boolean {
        val ids=rows.mapNotNull{it.definitionId}
        val spells=rows.mapNotNull{row->row.spellId?.let{if(PersonalResidentialAssociation.isReference(it))
            row.ownerProfileId+":"+PersonalResidentialAssociation.spellId(it) else it}}
        return rows.size<=20&&rows.all{it.valid()}&&rows.map{it.name}.distinct().size==rows.size&&
            ids.distinct().size==ids.size&&spells.distinct().size==spells.size
    }
    fun permitsEdit(before:List<ResidentialScene>,after:List<ResidentialScene>,profile:String?):Boolean {
        if(!valid(before)||!valid(after))return false
        val removed=before.filterNot{it in after}
        val added=after.filterNot{it in before}
        if(removed.any{!it.ownedBy(profile)}||added.any{!it.ownedBy(profile)||!it.identified()})return false
        return added.all{next->
            val previous=before.singleOrNull{it.definitionId!=null&&it.definitionId==next.definitionId}
            if(previous==null)next.revision==1
            else previous.ownerProfileId==next.ownerProfileId&&previous.revision<Int.MAX_VALUE&&
                next.revision==previous.revision+1
        }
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
    protectedActionTarget(if(scene.identified())"residential-execution-v2" else "residential-execution-v1",scene.name,scene.provider.name,scene.base,
        scene.window.startMinute.toString(),scene.window.endMinute.toString(),scene.window.zone,
        scene.spellId.orEmpty(),voice.toString(),certificate.lowercase(),scene.steps.size.toString(),
        *(if(scene.identified())listOf(scene.definitionId.orEmpty(),scene.revision.toString(),scene.ownerProfileId.orEmpty())else emptyList()).toTypedArray(),
        *scene.steps.flatMap{listOf(it.resource,it.on.toString())}.toTypedArray())

data class SceneStepResult(val step:ResidentialStep,val result:HomeObservation)
data class SceneExecution(val steps:List<SceneStepResult>,val remaining:Int)
interface ResidentialPort {
    fun read(step:ResidentialStep):Boolean?
    fun write(step:ResidentialStep):Boolean
    fun observe(step:ResidentialStep):HomeObservation =
        read(step)?.let{HomeObservation(HomeResult.CONFIRMED,if(it)"on" else "off")}?:HomeObservation(HomeResult.UNAVAILABLE,null)
}
/** Versioned delivery of the exact selected residential route; never a grant.
 * A provider may be absent. No other route is selected implicitly. */
data class ResidentialAdapterDelivery(val provider:SceneProvider,val base:String,val steps:List<ResidentialStep>,
    val port:ResidentialPort?,val schemaVersion:Int=VERSION){
    companion object{
        const val VERSION=1
        fun forScene(scene:ResidentialScene,port:ResidentialPort?)=
            ResidentialAdapterDelivery(scene.provider,scene.base,scene.steps.toList(),port)
    }
    fun compatible(scene:ResidentialScene)=schemaVersion==VERSION&&scene.valid()&&provider==scene.provider&&
        base==scene.base&&steps==scene.steps&&port!=null
}
/** A one-shot in-memory grant. Never serialized, scheduled in background or restored on restart. */
class ResidentialGrant(scene:ResidentialScene,private val start:Long,private val pause:()->Unit=LateReport::pause) {
    private val scene=scene.copy(steps=scene.steps.toList())
    private var consumed=false
    fun executeDelivered(delivery:ResidentialAdapterDelivery?,confirmed:Boolean,
        monotonic:()->Long,wall:()->Long,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,voice:Boolean,certificate:String,context:SecurityContext?,
        tvShutdownConfirmed:Boolean=false,active:()->Boolean):SceneExecution{
        if(delivery?.compatible(scene)!=true)return SceneExecution(emptyList(),scene.steps.size)
        return executeAuthorized(confirmed,checkNotNull(delivery.port),monotonic,wall,authority,grant,voice,certificate,context,tvShutdownConfirmed,active)
    }
    fun executeScheduledDelivery(delivery:ResidentialAdapterDelivery?,monotonic:()->Long,wall:()->Long,active:()->Boolean):SceneExecution{
        if(delivery?.compatible(scene)!=true)return SceneExecution(emptyList(),scene.steps.size)
        return execute(true,checkNotNull(delivery.port),monotonic,wall,active)
    }
    /** Interactive scene consumer: bind every step and readback to the original
     * grant and versioned context; the scheduled path has a separate durable gate. */
    @Synchronized fun executeAuthorized(confirmed:Boolean,port:ResidentialPort,
        monotonic:()->Long,wall:()->Long,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,voice:Boolean,certificate:String,context:SecurityContext?,
        tvShutdownConfirmed:Boolean=false,active:()->Boolean):SceneExecution {
        val target=residentialExecutionTarget(scene,voice,certificate)
        if(consumed||!confirmed||(PersonalResidentialAssociation.isReference(scene.spellId)&&(grant?.physicalOrigin==null||voice||grant.personalSpell?.let(PersonalResidentialAssociation::reference)!=scene.spellId))||(scene.identified()&&!scene.ownedBy(context?.profileId))||(scene.requiresTvShutdownConfirmation()&&!tvShutdownConfirmed)||!scene.valid()||!active()||
            !authority.beginOnceForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,target,context))
            return SceneExecution(emptyList(),scene.steps.size)
        return executeInternal(confirmed,port,monotonic,wall){
            active()&&authority.decisionForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,target,context)==PolicyDecision.ALLOW
        }
    }

    @Synchronized fun execute(confirmed:Boolean,port:ResidentialPort,monotonic:()->Long,wall:()->Long,active:()->Boolean):SceneExecution {
        if(PersonalResidentialAssociation.isReference(scene.spellId))return SceneExecution(emptyList(),scene.steps.size)
        return executeInternal(confirmed,port,monotonic,wall,active)
    }
    private fun executeInternal(confirmed:Boolean,port:ResidentialPort,monotonic:()->Long,wall:()->Long,active:()->Boolean):SceneExecution {
        if(consumed)return SceneExecution(emptyList(),scene.steps.size)
        consumed=true
        val results=mutableListOf<SceneStepResult>()
        fun permitted():Boolean {
            val now=monotonic()
            return confirmed&&scene.valid()&&active()&&now>=start&&now-start<60000&&scene.window.permits(wall())
        }
        for(step in scene.steps){
            if(!permitted())break
            val before=runCatching{port.observe(step)}.getOrNull()
            if(!permitted())break
            fun power(observation:HomeObservation?)=if(observation?.result==HomeResult.CONFIRMED)when(observation.state){"on"->true;"off"->false;else->null}else null
            val prior=power(before)
            if(prior==null){results+=SceneStepResult(step,HomeObservation(if(before?.result==HomeResult.UNSUPPORTED)HomeResult.UNSUPPORTED else HomeResult.UNAVAILABLE,null));break}
            if(prior==step.on){results+=SceneStepResult(step,HomeObservation(HomeResult.CONFIRMED,if(prior)"on" else "off"));continue}
            val sent=runCatching{port.write(step)}.getOrDefault(false)
            val observed=if(sent)LateReport.look(::permitted,pause,{power(runCatching{port.observe(step)}.getOrNull())}){it==step.on} else null
            val outcome=if(observed==step.on&&permitted())HomeResult.CONFIRMED else HomeResult.REQUESTED_UNCONFIRMED
            results+=SceneStepResult(step,HomeObservation(outcome,observed?.let{if(it)"on" else "off"}))
            if(outcome!=HomeResult.CONFIRMED)break
        }
        return SceneExecution(results,scene.steps.size-results.size)
    }
}
