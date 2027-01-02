package br.com.mundomagia.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

enum class VirtualDevice { LIGHT, TELEVISION }
enum class VirtualOperation(val device:VirtualDevice,val maxValue:Int) {
    LIGHT_POWER(VirtualDevice.LIGHT,1), LIGHT_BRIGHTNESS(VirtualDevice.LIGHT,100),
    TV_POWER(VirtualDevice.TELEVISION,1), TV_VOLUME(VirtualDevice.TELEVISION,30)
}
data class VirtualAction(val operation:VirtualOperation,val value:Int)
data class SceneWindow(val startMinute:Int,val endMinute:Int,val zone:String) {
    init { require(startMinute in 0..1439&&endMinute in 0..1439);ZoneId.of(zone) }
    fun permits(epochMs:Long):Boolean {
        val local=ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMs),ZoneId.of(zone))
        val minute=local.hour*60+local.minute
        return covers(minute)
    }
    /** An hour of the day, in minutes, on the clock of this window. */
    fun covers(minute:Int)=if(startMinute==endMinute)false else if(startMinute<endMinute)minute in startMinute until endMinute else minute>=startMinute||minute<endMinute
}
data class VirtualScene(val name:String,val actions:List<VirtualAction>,val window:SceneWindow?=null) {
    fun valid()=name.isNotBlank()&&name.length<=40&&actions.size in 1..12&&actions.all{it.value in 0..it.operation.maxValue}
}
data class PreviewInvocation(val eventId:String,val sessionId:String,val profileId:String,val source:Source,val context:Context,val issuedAt:Long)
data class PreviewSession(val sessionId:String,val profileId:String,val startedAt:Long,val expiresAt:Long)
enum class PreviewOutcome { SIMULATED_APPLIED, SIMULATED_FAILURE }
data class PreviewActionResult(val action:VirtualAction,val outcome:PreviewOutcome)
data class PreviewReport(val blockedReason:String?,val results:List<PreviewActionResult>) {
    val partial get()=results.any{it.outcome==PreviewOutcome.SIMULATED_APPLIED}&&results.any{it.outcome==PreviewOutcome.SIMULATED_FAILURE}
}
class VirtualSceneEngine {
    private var session:PreviewSession?=null
    private var authorizedContext:SecurityContext?=null
    private var authorizedAuthority:ProtectedSessionAuthority?=null
    private val ledger=mutableSetOf<String>()
    private val values=VirtualOperation.entries.associateWith{0}.toMutableMap()
    private var prior:Map<VirtualOperation,Int>?=null
    fun open(value:PreviewSession){
        require(value.sessionId.isNotBlank()&&value.profileId.isNotBlank()&&value.startedAt>=0&&value.expiresAt>value.startedAt&&value.expiresAt-value.startedAt<=300000)
        session=value;ledger.clear();prior=null;authorizedContext=null;authorizedAuthority=null
    }
    /** Real consumer of the central local-only policy. The engine has no physical port. */
    fun openAuthorized(value:PreviewSession,authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean =
        authority.localSimulation(context){
            if(value.profileId!=(context?.profileId?:"local-preview"))false else{open(value);authorizedContext=context;authorizedAuthority=authority;true}
        }?:false
    fun runAuthorized(scene:VirtualScene,event:PreviewInvocation,now:Long,wallMs:Long,
        authority:ProtectedSessionAuthority,context:SecurityContext?,fault:VirtualDevice?=null):PreviewReport =
        authority.localSimulation(context){
            if(authorizedAuthority!==authority||authorizedContext!=context||event.profileId!=(context?.profileId?:"local-preview"))PreviewReport("Perfil virtual inválido",emptyList())
            else run(scene,event,now,wallMs,fault)
        }?:PreviewReport("Contexto local indisponível, inválido ou revogado",emptyList())
    fun restoreAuthorized(now:Long,authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean =
        authority.localSimulation(context){
            authorizedAuthority===authority&&authorizedContext==context&&session?.profileId==(context?.profileId?:"local-preview")&&restore(now)
        }?:false
    fun stop(){session=null;ledger.clear();prior=null;authorizedContext=null;authorizedAuthority=null}
    fun snapshot():Map<VirtualOperation,Int> = values.toMap()
    fun preview(scene:VirtualScene):List<VirtualAction> = if(scene.valid())scene.actions.toList() else emptyList()
    fun run(scene:VirtualScene,event:PreviewInvocation,now:Long,wallMs:Long,fault:VirtualDevice?=null):PreviewReport {
        fun deny(reason:String)=PreviewReport(reason,emptyList())
        val s=session?:return deny("Sessão virtual encerrada")
        if(!scene.valid()||event.eventId.isBlank())return deny("Cena inválida")
        if(event.source!=Source.SIMULATED||event.context!=Context.LAB||event.sessionId!=s.sessionId||event.profileId!=s.profileId)return deny("Origem ou sessão inválida")
        if(now !in s.startedAt until s.expiresAt||event.issuedAt !in s.startedAt..now||now-event.issuedAt>5000)return deny("Evento expirado")
        if(scene.window?.permits(wallMs)==false)return deny("Fora do horário permitido")
        if(ledger.size>=1000||!ledger.add(event.eventId))return deny("Evento duplicado ou limite atingido")
        prior=values.toMap()
        val results=scene.actions.map{ action ->
            if(action.operation.device==fault)PreviewActionResult(action,PreviewOutcome.SIMULATED_FAILURE)
            else { values[action.operation]=action.value;PreviewActionResult(action,PreviewOutcome.SIMULATED_APPLIED) }
        }
        return PreviewReport(null,results)
    }
    fun restore(now:Long):Boolean{
        val s=session?:return false
        val previous=prior?:return false
        if(now !in s.startedAt until s.expiresAt)return false
        values.clear();values.putAll(previous);prior=null;return true
    }
}
object CustomSpellRules {
    fun validName(name:String,existing:Collection<String>):Boolean {
        val n=ClosedVocabulary.normalize(name)
        return n.length in 3..40&&n.all{it.isLetter()||it==' '}&&SpellBook.entries.none{ClosedVocabulary.normalize(it.name)==n}&&existing.none{ClosedVocabulary.normalize(it)==n}
    }
}
