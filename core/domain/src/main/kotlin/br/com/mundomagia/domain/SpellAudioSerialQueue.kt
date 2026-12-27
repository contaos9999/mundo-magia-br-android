package br.com.mundomagia.domain

/** Bounded, non-preemptive confirmation queue. Caller owns current playback and
 * security checks. Expiration is not recognition failure; never play stale feedback. */
class SpellAudioSerialQueue<T>(private val capacity:Int=8, private val presentationAgeMs:Long=SpellAudioEventGate.MAX_AGE_MS) {
    data class Entry<T>(val issuedAt:Long,val payload:T)
    enum class Admission { ACCEPTED, EXPIRED, FULL }
    private val pending=ArrayDeque<Entry<T>>()
    init { require(capacity in 1..32); require(presentationAgeMs in SpellAudioEventGate.MAX_AGE_MS..15_000L) }
    private fun fresh(at:Long,now:Long,limit:Long)=at>=0&&now>=at&&now-at<=limit
    val size get()=pending.size
    fun offer(at:Long,payload:T,now:Long):Admission {
        if(!fresh(at,now,SpellAudioEventGate.MAX_AGE_MS))return Admission.EXPIRED
        if(pending.size>=capacity)return Admission.FULL
        pending.addLast(Entry(at,payload));return Admission.ACCEPTED
    }
    fun expire(now:Long):Int {
        val before=pending.size
        pending.removeAll{!fresh(it.issuedAt,now,presentationAgeMs)}
        return before-pending.size
    }
    fun poll(now:Long):T? { expire(now);return pending.removeFirstOrNull()?.payload }
    fun nextExpiration():Long?=pending.minOfOrNull{it.issuedAt+presentationAgeMs+1}
    fun clear():Int { val n=pending.size;pending.clear();return n }
}
