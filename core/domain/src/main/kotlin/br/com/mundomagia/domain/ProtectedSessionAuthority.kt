package br.com.mundomagia.domain

import java.security.MessageDigest

/** Volatile authorization. No persisted, simulated or transferable grant. */
enum class ProtectedScope(val maximumMs:Long) {
    LAN_DUEL(480_000),
    MATTER_FABRIC(30_000),
    MATTER_DISCOVER(30_000),
    MATTER_READ(120_000),
    MATTER_LIGHT(120_000),
    HOME_ASSISTANT_READ(120_000),
    HOME_ASSISTANT_POWER(30_000),
    RESIDENTIAL_SCENE(60_000),
    VOICE_LIGHT(30_000),
    TV_READ(30_000),
    TV_POWER(30_000),
    TV_PAIR(120_000),
    TV_REVOKE(30_000),
    SCHEDULE_INSTALL(30_000),
}
class ProtectedSessionAuthority(private val monotonic:()->Long){
    class Grant internal constructor(internal val generation:Int,internal val scope:ProtectedScope,
        internal val target:String,internal val issued:Long,internal val expires:Long)
    private var epoch=0
    private var current:Grant?=null
    @Synchronized fun generation()=epoch
    @Synchronized fun revokeAll():Int{
        current=null
        // Wrap only after clearing the grant; reference equality prevents stale reuse.
        epoch=if(epoch==Int.MAX_VALUE)0 else epoch+1
        return epoch
    }
    @Synchronized fun issue(expected:Int,scope:ProtectedScope,target:String,pinVerified:Boolean,explicit:Boolean,
        durationMs:Long=scope.maximumMs):Grant?{
        val now=monotonic()
        if(expected!=epoch||current!=null||!pinVerified||!explicit||target.isBlank()||target.length>512||
            target.any{it.isISOControl()}||durationMs !in 1..scope.maximumMs||now<0||now>Long.MAX_VALUE-durationMs)return null
        return Grant(epoch,scope,target,now,now+durationMs).also{current=it}
    }
    @Synchronized fun allows(grant:Grant?,scope:ProtectedScope,target:String):Boolean{
        val now=monotonic()
        return grant!=null&&grant===current&&grant.generation==epoch&&grant.scope==scope&&grant.target==target&&now>=grant.issued&&now<grant.expires
    }
    /** Enqueue only a non-blocking operation; an accepted operation may already be in transit. */
    @Synchronized fun dispatch(grant:Grant?,scope:ProtectedScope,target:String,enqueue:()->Boolean):Boolean {
        return allows(grant,scope,target)&&enqueue()
    }
    @Synchronized fun revoke(grant:Grant?){
        if(grant!=null&&grant===current)current=null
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
