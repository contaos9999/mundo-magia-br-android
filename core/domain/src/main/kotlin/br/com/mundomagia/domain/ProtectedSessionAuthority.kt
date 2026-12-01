package br.com.mundomagia.domain

/** Volatile authorization. No persisted, simulated or transferable grant. */
enum class ProtectedScope(val maximumMs:Long) {
    LAN_DUEL(480000), MATTER_READ(120000), MATTER_LIGHT(120000)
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
    @Synchronized fun revoke(grant:Grant?){
        if(grant!=null&&grant===current)current=null
    }
}
