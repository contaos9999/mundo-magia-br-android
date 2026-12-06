package br.com.mundomagia.domain

import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference

/** Volatile authorization. No persisted, simulated or transferable grant. */
enum class ProtectedScope(val maximumMs:Long) {
    LAN_DUEL(480_000),
    CASTER_LAB(300_000),
    TV_LAN_DISPLAY(300_000),
    CAST_DISPLAY(300_000),
    TV_EXTERNAL_DISPLAY(300_000),
    RESIDENTIAL_DIAGNOSTIC(30_000),
    REMOTE_ROOM(300_000),
    REMOTE_RANKING(30_000),
    MATTER_PLATFORM_COMMISSION(15_000),
    MATTER_FABRIC(30_000),
    MATTER_DISCOVER(30_000),
    MATTER_TRUST_REVIEW(150_000),
    MATTER_PAIR(240_000),
    MATTER_REMOVE(60_000),
    MATTER_READ(120_000),
    MATTER_LIGHT(120_000),
    HOME_ASSISTANT_READ(120_000),
    HOME_ASSISTANT_POWER(30_000),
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
    }
    /** Opaque marker valid only for the local duel engine, never a transport grant. */
    internal class LocalDuelLease internal constructor(internal val marker:Any,internal val context:SecurityContext)
    private var duelMarker=Any()
    private var epoch=0
    private var profileId:String?=null
    private var current:Grant?=null
    private val localRevocationWatches = mutableMapOf<LocalRevocationWatch, () -> Unit>()
    private val acousticResourceOwner = AtomicReference<Any?>()

    // Resource exclusion only. Revocation does not release ownership before quiescence.
    internal fun reserveAcousticResources(owner: Any): Boolean = acousticResourceOwner.compareAndSet(null, owner)

    internal fun releaseAcousticResources(owner: Any) {
        check(acousticResourceOwner.compareAndSet(owner, null))
    }
    /** M32 consumes the current M12 contract. Legacy storage must be decoded
     * by PreferencesSchema first; an unknown or absent contract fails closed. */
    fun settingsPolicy(version:Int?,settings:LocalPreferences?):LocalFeaturePolicy =
        if(version!=PreferencesSchema.VERSION||settings==null)LocalFeaturePolicy(false,false,1.0)
        else LocalFeaturePolicy(settings.sound,!settings.reducedMotion,settings.sensitivity.minConfidence)
    @Synchronized fun generation()=epoch
    @Synchronized fun securityContext()=SecurityContext(epoch,profileId)
    // Called under the authority monitor. A delayed issuance from the old context must fail,
    // even when only its individual grant was revoked rather than all sessions.
    private fun invalidateLocked(preserveLocalDuel:Boolean=false):Pair<Int, (()->Unit)?> {
        if(!preserveLocalDuel)duelMarker=Any()
        val revoked=current
        current=null
        epoch=if(epoch==Int.MAX_VALUE)0 else epoch+1
        val callback=revoked?.onRevoked
        if(revoked!=null)revoked.onRevoked=null
        if (localRevocationWatches.isEmpty()) return epoch to callback
        val (acoustic, other) = localRevocationWatches.entries.partition { it.key.acoustic }
        val localCallbacks = (acoustic + other).map { it.value }
        localRevocationWatches.clear()
        return epoch to {
            // One consumer failing to cancel cannot block another consumer or the transport.
            localCallbacks.forEach { runCatching(it) }
            callback?.invoke()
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
    @Synchronized fun issue(expected:Int,scope:ProtectedScope,target:String,pinVerified:Boolean,explicit:Boolean,
        durationMs:Long=scope.maximumMs):Grant?{
        val now=monotonic()
        if(expected!=epoch||current!=null||!pinVerified||!explicit||target.isBlank()||target.length>512||
            target.any{it.isISOControl()}||durationMs !in 1..scope.maximumMs||now<0||now>Long.MAX_VALUE-durationMs)return null
        return Grant(securityContext(),scope,target,now,now+durationMs).also{current=it}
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
        if(grant!==current||grant.context!=context)return PolicyDecision.STALE_CONTEXT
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

    /** Observe invalidation of this exact current context without issuing a grant. */
    @Synchronized
    fun watchLocalRevocation(context: SecurityContext?, cancel: () -> Unit): AutoCloseable? =
        registerLocalRevocationWatch(context, false, cancel)

    internal class LocalRevocationWatch internal constructor(
        private val authority: ProtectedSessionAuthority,
        internal val context: SecurityContext,
        internal val acoustic: Boolean,
    ) : AutoCloseable {
        override fun close() {
            synchronized(authority) { authority.localRevocationWatches.remove(this) }
        }
    }

    @Synchronized
    internal fun watchAcousticRevocation(
        context: SecurityContext,
        cancel: () -> Unit,
    ): LocalRevocationWatch? = registerLocalRevocationWatch(context, true, cancel)

    private fun registerLocalRevocationWatch(
        context: SecurityContext?,
        acoustic: Boolean,
        cancel: () -> Unit,
    ): LocalRevocationWatch? {
        if (decisionForLocalContext(context) != PolicyDecision.LOCAL_ONLY) return null
        val registration = LocalRevocationWatch(this, checkNotNull(context), acoustic)
        localRevocationWatches[registration] = cancel
        return registration
    }

    /**
     * Commit a bounded acoustic state update against the same monitor as revocation.
     * Only the initial slot reservation can omit the watch. A watched update also
     * requires current membership, even if a cancellation callback has yet to run.
     * The update may take the coordinator lock and must not call clients, the engine,
     * a scheduler, or I/O. The coordinator never takes this monitor under its lock.
     */
    @Synchronized
    internal fun <T : Any> localAcousticUpdate(
        context: SecurityContext,
        watch: LocalRevocationWatch?,
        update: () -> T?,
    ): T? {
        if (decisionForLocalContext(context) != PolicyDecision.LOCAL_ONLY) return null
        if (watch != null && (!watch.acoustic || watch.context != context || watch !in localRevocationWatches)) {
            return null
        }
        return update()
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
        if(lease!=null&&lease.marker===duelMarker&&lease.context==context&&context?.profileId==profileId)block() else null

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
            if(grant!=null&&grant===current)invalidateLocked(grant.scope in setOf(ProtectedScope.TV_LAN_DISPLAY,ProtectedScope.CAST_DISPLAY,ProtectedScope.TV_EXTERNAL_DISPLAY)).second else null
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
