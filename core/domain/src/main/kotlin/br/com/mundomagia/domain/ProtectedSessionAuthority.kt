package br.com.mundomagia.domain

import java.security.MessageDigest

/** Volatile authorization. No persisted, simulated or transferable grant.
 * The house key, the pairing of lamps and the room over the internet also need the phone's own fingerprint or lock. */
enum class ProtectedScope(val maximumMs:Long,val needsDeviceOwner:Boolean=false) {
    /** Two minutes of invitation and thirty of game. */
    LAN_DUEL(1_980_000),
    /** The wand asks no password and has no short limit; the connection itself ends the session. */
    CASTER_LAB(43_200_000),
    /** Three minutes to type the key on the television, then five of game. */
    TV_LAN_DISPLAY(2_160_000),
    CAST_DISPLAY(1_980_000),
    TV_EXTERNAL_DISPLAY(1_980_000),
    RESIDENTIAL_DIAGNOSTIC(30_000),
    REMOTE_ROOM(300_000,true),
    REMOTE_RANKING(30_000),
    MATTER_PLATFORM_COMMISSION(15_000,true),
    MATTER_FABRIC(30_000),
    MATTER_DISCOVER(30_000),
    MATTER_TRUST_REVIEW(150_000),
    MATTER_PAIR(240_000,true),
    MATTER_REMOVE(60_000,true),
    MATTER_READ(120_000),
    MATTER_LIGHT(120_000),
    HOME_ASSISTANT_READ(120_000),
    HOME_ASSISTANT_POWER(30_000),
    HOME_ASSISTANT_CREDENTIAL(30_000,true),
    GOOGLE_HOME_ACCESS(120_000),
    GOOGLE_HOME_DISCOVER(30_000),
    GOOGLE_HOME_LIGHT_READ(30_000),
    GOOGLE_HOME_LIGHT_WRITE(30_000),
    RESIDENTIAL_SCENE(60_000),
    SCENE_EDIT(30_000),
    VOICE_LIGHT(30_000),
    TV_READ(30_000),
    TV_POWER(30_000),
    TV_PAIR(120_000),
    TV_REVOKE(30_000),
    SCHEDULE_INSTALL(30_000),
}
/** Runtime context, not a credential or a persisted authorization. Null profile is the local parent context. */
data class SecurityContext(val generation:Int,val profileId:String?,val schemaVersion:Int=VERSION){
    companion object {
        const val VERSION=1
        internal fun validProfile(id:String?)=id==null||(id.isNotBlank()&&id.length<=128&&id.none{it.isISOControl()})
    }
}
/** Settings are local presentation constraints, never credentials for effects. */
data class LocalFeaturePolicy(val audio:Boolean,val motion:Boolean,val minimumConfidence:Double)
enum class PolicyDecision {
    ALLOW, NO_GRANT, STALE_CONTEXT, WRONG_SCOPE, WRONG_TARGET, EXPIRED,
    CONTEXT_UNAVAILABLE, INVALID_CONTEXT, UNSUPPORTED_CONTEXT_VERSION, LOCAL_ONLY
}
class ProtectedSessionAuthority(private val monotonic:()->Long){
    class Grant internal constructor(internal val context:SecurityContext,internal val scope:ProtectedScope,
        internal val target:String,internal val issued:Long,internal val expires:Long) {
        internal var onRevoked:(()->Unit)?=null
        internal var started=false
        internal var physicalMarker:Any?=null
        internal var physicalIntent:PhysicalGestureIntent?=null
        internal var physicalOrigin:Grant?=null
        internal var personalSpell:PersonalSpell?=null
        internal var physicalLink:PhysicalLinkFence?=null
        internal val nativeSceneWrites=mutableSetOf<String>()
    }
    /** Opaque marker valid only for the local duel engine, never a transport grant. */
    internal class LocalDuelLease internal constructor(internal val marker:Any,internal val context:SecurityContext)
    private var duelMarker=Any()
    private var epoch=0
    private var profileId:String?=null
    private var current:Grant?=null
    private var duelCaster:Grant?=null
    /** M32 consumes the current M12 contract. Legacy storage must be decoded
     * by PreferencesSchema first; an unknown or absent contract fails closed. */
    fun settingsPolicy(version:Int?,settings:LocalPreferences?):LocalFeaturePolicy =
        if(version!=PreferencesSchema.VERSION||settings==null)LocalFeaturePolicy(false,false,1.0)
        else LocalFeaturePolicy(settings.sound,!settings.reducedMotion,settings.sensitivity.minConfidence)
    /** One local retry after a finalized simulated gesture. No grant issuance or
     * revocation is bypassed: a live protected grant always requires normal stop. */
    @Synchronized fun continueLocalGesture(receipt:GestureAudioReceipt?,profile:String):Boolean {
        if(receipt==null||profile.isBlank()||receipt.context.profileId!=profile||current!=null||
            decisionForLocalContext(receipt.context)!=PolicyDecision.LOCAL_ONLY)return false
        return receipt.consumeLocalRetry(this,monotonic())
    }
    @Synchronized fun generation()=epoch
    @Synchronized fun securityContext()=SecurityContext(epoch,profileId)
    // Called under the authority monitor. A delayed issuance from the old context must fail,
    // even when only its individual grant was revoked rather than all sessions.
    private fun invalidateLocked(preserveLocalDuel:Boolean=false):Pair<Int, (()->Unit)?> {
        if(!preserveLocalDuel)duelMarker=Any()
        val revoked=current
        current=null
        val cancelCaster=discardDuelCasterLocked()
        epoch=if(epoch==Int.MAX_VALUE)0 else epoch+1
        val callback=revoked?.onRevoked
        if(revoked!=null){revoked.onRevoked=null;revoked.physicalMarker=null;revoked.physicalIntent=null}
        return epoch to if(cancelCaster==null)callback else {
            { try { cancelCaster() } finally { callback?.invoke() } }
        }
    }
    fun revokeAll():Int{
        val (next,cancel)=synchronized(this){invalidateLocked()}
        cancel?.invoke()
        return next
    }
    fun bindProfile(nextProfileId:String?):Int{
        require(SecurityContext.validProfile(nextProfileId))
        val (next,cancel)=synchronized(this){
            if(profileId==nextProfileId)return epoch
            profileId=nextProfileId
            invalidateLocked()
        }
        cancel?.invoke()
        return next
    }
    @Synchronized fun issue(expected:Int,scope:ProtectedScope,target:String,explicit:Boolean,deviceVerified:Boolean=false,
        durationMs:Long=scope.maximumMs):Grant?{
        val now=monotonic()
        if(expected!=epoch||current!=null||(!deviceVerified&&scope.needsDeviceOwner)||!explicit||target.isBlank()||target.length>512||
            target.any{it.isISOControl()}||durationMs !in 1..scope.maximumMs||now<0||now>Long.MAX_VALUE-durationMs)return null
        return Grant(securityContext(),scope,target,now,now+durationMs).also{current=it}
    }

    /** One capture-only Caster connection per authenticated LAN participant. */
    @Synchronized fun issueDuelCaster(parent:Grant,target:String,context:SecurityContext):Grant? {
        if(duelCaster!=null||context.profileId==null||!target.matches(Regex("[0-9a-f]{64}"))||
            decisionForContext(parent,ProtectedScope.LAN_DUEL,parent.target,context)!=PolicyDecision.ALLOW)return null
        val now=monotonic()
        if(now<parent.issued||now>=parent.expires||now>Long.MAX_VALUE-ProtectedScope.CASTER_LAB.maximumMs)return null
        return Grant(context,ProtectedScope.CASTER_LAB,target,now,
            minOf(parent.expires,now+ProtectedScope.CASTER_LAB.maximumMs)).also{duelCaster=it}
    }

    private fun discardDuelCasterLocked(): (()->Unit)? {
        val grant=duelCaster?:return null
        duelCaster=null
        grant.physicalMarker=null
        grant.physicalIntent=null
        val cancel=grant.onRevoked
        grant.onRevoked=null
        return cancel
    }

    /** Admit only a fresh IMU intent from this participant's current bound link. */
    @Synchronized fun submitDuelGesture(parent:Grant,intent:PhysicalGestureIntent,submit:(DuelMove,()->Boolean)->Boolean):Boolean {
        val origin=intent.origin
        if(origin.grant!==duelCaster||origin.grant.physicalIntent!==intent||origin.personalSpells!=null||
            decisionForContext(parent,ProtectedScope.LAN_DUEL,parent.target,origin.context)!=PolicyDecision.ALLOW||
            decisionForContext(origin.grant,ProtectedScope.CASTER_LAB,origin.target,origin.context)!=PolicyDecision.ALLOW)return false
        origin.grant.physicalIntent=null
        val now=monotonic()
        if(now<intent.issuedAt||now-intent.issuedAt>=5000)return false
        val move=when(intent.spellId){
            "stupefy"->DuelMove.ATTACK
            "protego"->DuelMove.DEFEND
            "episkey"->DuelMove.REST
            else->return false
        }
        return submit(move) {
            decisionForContext(origin.grant,ProtectedScope.CASTER_LAB,origin.target,origin.context)==PolicyDecision.ALLOW
        }
    }
    @Synchronized internal fun bindPhysicalLink(grant:Grant,fence:PhysicalLinkFence):Boolean{
        if(grant.physicalLink!=null||!fence.live()||
            decisionForContext(grant,ProtectedScope.CASTER_LAB,grant.target,grant.context)!=PolicyDecision.ALLOW)return false
        grant.physicalLink=fence
        return true
    }

    // Physical gesture provenance is bound to the actual current Caster grant.
    @Synchronized internal fun openPhysicalGesture(grant:Grant?,target:String,context:SecurityContext,
        connection:Long,modelScope:String,modelVersion:Int,startedAt:Long,personalSpells:List<PersonalSpell>?=null):PhysicalGestureOrigin?{
        val now=monotonic()
        if(startedAt<0||startedAt>now||now-startedAt>1000||grant?.physicalLink?.live()!=true||context.profileId==null||connection<=0||modelScope.isBlank()||modelScope.length>128||
            modelVersion<=0||decisionForContext(grant,ProtectedScope.CASTER_LAB,target,context)!=PolicyDecision.ALLOW)return null
        val personal=if(personalSpells==null)null else (PersonalResidentialAssociation.eligible(true,context.profileId,personalSpells)?.takeIf{it.isNotEmpty()}?.associateBy{it.id}?:return null)
        val origin=checkNotNull(grant)
        val marker=Any()
        origin.physicalMarker=marker
        origin.physicalIntent=null
        return PhysicalGestureOrigin(origin,target,context,connection,modelScope,modelVersion,marker,personal)
    }

    @Synchronized internal fun physicalGestureLive(origin:PhysicalGestureOrigin):Boolean =
        origin.grant.physicalMarker===origin.marker&&
            decisionForContext(origin.grant,ProtectedScope.CASTER_LAB,origin.target,origin.context)==PolicyDecision.ALLOW

    @Synchronized internal fun completePhysicalGesture(origin:PhysicalGestureOrigin,id:String,finishedAt:Long):PhysicalGestureIntent?{
        val now=monotonic()
        if(!physicalGestureLive(origin)||finishedAt<0||finishedAt>now||now-finishedAt>1000||
            (if(origin.personalSpells==null)SpellBook.byId(id)==null else id !in origin.personalSpells))return null
        origin.grant.physicalMarker=null
        val receipt=if(origin.personalSpells==null&&CanonicalSpell62.find(id)!=null)
            GestureAudioReceipt(id,java.util.UUID.randomUUID().toString(),now,origin.context,this) else null
        return PhysicalGestureIntent(origin,id,now,receipt).also{origin.grant.physicalIntent=it}
    }

    @Synchronized fun discardPhysicalGesture(intent:PhysicalGestureIntent){
        if(intent.origin.grant.physicalIntent===intent)intent.origin.grant.physicalIntent=null
    }

    /** Atomic single-grant replacement, not a second authorization.
     * The Caster caller has stopped acquisition, and its old watcher is detached
     * here without invoking it. Physical link loss revokes either grant by origin.
     * The new grant's normal watcher slot remains available to the HTTP transport.
     */
    @Synchronized fun handoffPhysicalScene(intent:PhysicalGestureIntent,scene:ResidentialScene,certificate:String,
        connection:Long,modelScope:String,modelVersion:Int,explicit:Boolean,wall:Long,
        personalEnabled:Boolean=false,currentPersonal:List<PersonalSpell>?=null):Grant?{
        val origin=intent.origin
        val old=origin.grant
        if(old!==current||old.physicalIntent!==intent)return null
        // Consume even an unsuccessful confirmation; a retry needs a new gesture.
        old.physicalIntent=null
        val now=monotonic()
        if(!explicit||old.onRevoked==null||
            decisionForContext(old,ProtectedScope.CASTER_LAB,origin.target,origin.context)!=PolicyDecision.ALLOW||
            !intent.matchesLink(origin.context,connection,modelScope,modelVersion)||
            now<intent.issuedAt||now-intent.issuedAt>=PhysicalGestureIntent.CONFIRM_MS||
            !scene.valid()||(scene.identified()&&!scene.ownedBy(origin.context.profileId))||!PersonalResidentialAssociation.matchesIntent(scene,intent,personalEnabled,currentPersonal)||
            scene.requiresTvShutdownConfirmation()||!scene.window.permits(wall)||
            (scene.provider==SceneProvider.HUE&&!certificate.matches(Regex("[0-9a-fA-F]{64}"))))return null
        val target=residentialExecutionTarget(scene,false,certificate)
        val duration=minOf(old.expires-now,ProtectedScope.RESIDENTIAL_SCENE.maximumMs)
        if(duration<=0||now>Long.MAX_VALUE-duration)return null
        val next=Grant(origin.context,ProtectedScope.RESIDENTIAL_SCENE,target,now,now+duration)
        next.physicalOrigin=old
        next.personalSpell=intent.personalSpell
        next.physicalLink=old.physicalLink
        old.physicalMarker=null
        old.onRevoked=null
        current=next
        return next
    }

    /** Called when the live catalogue changes or becomes unavailable.
     * Invalidate only the exact active personal grant, under the same monitor as sends.
     * Invoke cancellation outside the monitor; never revive a revoked grant. */
    fun revalidatePersonalScene(grant:Grant?,enabled:Boolean,provided:List<PersonalSpell>?):Boolean{
        val cancel=synchronized(this){
            if(grant==null||grant!==current)return false
            val spell=grant.personalSpell?:return true
            val rows=PersonalResidentialAssociation.eligible(enabled,grant.context.profileId,provided)
            if(rows?.singleOrNull{it.id==spell.id}==spell)return true
            invalidateLocked().second
        }
        cancel?.invoke()
        return false
    }

    /** Link loss can race the handoff; it invalidates whichever grant currently
     * owns that exact origin, never an unrelated or subsequently connected grant.
     */
    fun revokePhysicalOrigin(origin:Grant?){
        val cancel=synchronized(this){
            val active=current
            if(origin!=null&&origin===duelCaster)discardDuelCasterLocked()
            else if(origin!=null&&origin.scope==ProtectedScope.CASTER_LAB&&
                (active===origin||active?.physicalOrigin===origin))invalidateLocked().second else null
        }
        cancel?.invoke()
    }

    /** Loss and the native send share the same monitor and linearization order.
     * No cancellation callback executes under this monitor. */
    internal fun losePhysicalLink(fence:PhysicalLinkFence){
        val cancel=synchronized(this){
            fence.markLost()
            val active=current
            if(duelCaster?.physicalLink===fence)discardDuelCasterLocked()
            else if(active?.physicalLink===fence)invalidateLocked().second else null
        }
        cancel?.invoke()
    }

    @Synchronized fun decision(grant:Grant?,scope:ProtectedScope,target:String):PolicyDecision{
        if(grant==null)return PolicyDecision.NO_GRANT
        return decisionForContext(grant,scope,target,grant.context)
    }
    /** Context is versioned data, not a bearer credential. Require the very
     * same live grant; never authorize a caller using a copied ALLOW value. */
    @Synchronized fun decisionForContext(grant:Grant?,scope:ProtectedScope,target:String,context:SecurityContext?):PolicyDecision{
        val local=decisionForLocalContext(context)
        if(local!=PolicyDecision.LOCAL_ONLY)return local
        if(grant==null)return PolicyDecision.NO_GRANT
        if((grant!==current&&grant!==duelCaster)||grant.context!=context||grant.physicalLink?.live()==false)return PolicyDecision.STALE_CONTEXT
        if(grant.scope!=scope)return PolicyDecision.WRONG_SCOPE
        if(grant.target!=target)return PolicyDecision.WRONG_TARGET
        val now=monotonic()
        if(now<grant.issued||now>=grant.expires)return PolicyDecision.EXPIRED
        return PolicyDecision.ALLOW
    }
    /** LOCAL_ONLY is deliberately different from ALLOW. It is valid only for
     * purely local simulated state, never a protected transport or grant. */
    @Synchronized fun decisionForLocalContext(context:SecurityContext?):PolicyDecision{
        if(context==null)return PolicyDecision.CONTEXT_UNAVAILABLE
        if(context.schemaVersion!=SecurityContext.VERSION)return PolicyDecision.UNSUPPORTED_CONTEXT_VERSION
        if(context.generation<0||!SecurityContext.validProfile(context.profileId))return PolicyDecision.INVALID_CONTEXT
        if(context!=securityContext())return PolicyDecision.STALE_CONTEXT
        return PolicyDecision.LOCAL_ONLY
    }
    /** Camera/AR preview is local only. No permission request, background
     * transition or stale profile can act as authorization to open a sensor. */
    @Synchronized fun cameraAccessAllowed(context:SecurityContext?,motionAllowed:Boolean,
        permissionGranted:Boolean,foreground:Boolean):Boolean=
        motionAllowed&&permissionGranted&&foreground&&decisionForLocalContext(context)==PolicyDecision.LOCAL_ONLY

    // Used only by the domain's pure local simulation engine, with no I/O.
    @Synchronized internal fun <T:Any> localSimulation(context:SecurityContext?,block:()->T):T? =
        if(decisionForLocalContext(context)==PolicyDecision.LOCAL_ONLY)block() else null

    @Synchronized internal fun openLocalDuel(context:SecurityContext?):LocalDuelLease? =
        if(decisionForLocalContext(context)==PolicyDecision.LOCAL_ONLY)LocalDuelLease(duelMarker,checkNotNull(context)) else null

    /** The original local session can survive only display-grant termination.
     * New grants still require the current central generation. */
    @Synchronized internal fun <T:Any> localDuelSimulation(lease:LocalDuelLease?,context:SecurityContext?,block:()->T):T? =
        if(lease!=null&&lease.marker===duelMarker&&lease.context==context&&context.profileId==profileId)block() else null

    @Synchronized fun allows(grant:Grant?,scope:ProtectedScope,target:String):Boolean =
        decision(grant,scope,target)==PolicyDecision.ALLOW
    @Synchronized fun beginOnce(grant:Grant?,scope:ProtectedScope,target:String):Boolean=
        beginOnceForContext(grant,scope,target,grant?.context)
    @Synchronized fun beginOnceForContext(grant:Grant?,scope:ProtectedScope,target:String,context:SecurityContext?):Boolean{
        if(decisionForContext(grant,scope,target,context)!=PolicyDecision.ALLOW||grant?.started!=false)return false
        grant.started=true
        return true
    }
    /** Enqueue only a non-blocking operation; an accepted operation may already be in transit. */
    @Synchronized fun dispatch(grant:Grant?,scope:ProtectedScope,target:String,enqueue:()->Boolean):Boolean {
        return allows(grant,scope,target)&&enqueue()
    }
    @Synchronized fun dispatchForContext(grant:Grant?,scope:ProtectedScope,target:String,context:SecurityContext?,enqueue:()->Boolean):Boolean{
        return decisionForContext(grant,scope,target,context)==PolicyDecision.ALLOW&&enqueue()
    }
    /** A revocation callback may run concurrently with operations for a newer grant. */
    @Synchronized fun watchRevocation(grant:Grant?,scope:ProtectedScope,target:String,cancel:()->Unit):AutoCloseable? {
        return watchForContext(grant,scope,target,grant?.context,cancel)
    }
    @Synchronized fun watchForContext(grant:Grant?,scope:ProtectedScope,target:String,context:SecurityContext?,cancel:()->Unit):AutoCloseable?{
        if(decisionForContext(grant,scope,target,context)!=PolicyDecision.ALLOW||grant?.onRevoked!=null)return null
        checkNotNull(grant).onRevoked=cancel
        return AutoCloseable {
            synchronized(this) {
                if(grant.onRevoked===cancel)grant.onRevoked=null
            }
        }
    }
    fun revoke(grant:Grant?){
        val cancel=synchronized(this){
            if(grant!=null&&grant===duelCaster)discardDuelCasterLocked()
            else if(grant!=null&&grant===current)invalidateLocked(grant.scope in setOf(ProtectedScope.TV_LAN_DISPLAY,ProtectedScope.CAST_DISPLAY,ProtectedScope.TV_EXTERNAL_DISPLAY)).second else null
        }
        cancel?.invoke()
    }
}

/** Hash length-prefixed UTF-8 fields to bind a grant to a stable action and its targets. */
fun protectedActionTarget(vararg fields: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (field in fields) {
        val bytes = field.toByteArray(Charsets.UTF_8)
        val length = bytes.size
        digest.update((length ushr 24).toByte())
        digest.update((length ushr 16).toByte())
        digest.update((length ushr 8).toByte())
        digest.update(length.toByte())
        digest.update(bytes)
    }
    return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
}
