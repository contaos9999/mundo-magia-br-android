package br.com.mundomagia.domain

/** Bounded, non-preemptive confirmation queue. Caller owns current playback and
 * security checks. Expiration is not recognition failure; never play stale feedback. */
class SpellAudioSerialQueue<T>(private val capacity:Int=8) {
    data class Entry<T>(val issuedAt:Long,val payload:T)
    enum class Admission { ACCEPTED, EXPIRED, FULL }
    private val pending=ArrayDeque<Entry<T>>()
    init { require(capacity in 1..32) }
    private fun fresh(at:Long,now:Long)=at>=0&&now>=at&&now-at<=SpellAudioEventGate.MAX_AGE_MS
    val size get()=pending.size
    fun offer(at:Long,payload:T,now:Long):Admission {
        if(!fresh(at,now))return Admission.EXPIRED
        if(pending.size>=capacity)return Admission.FULL
        pending.addLast(Entry(at,payload));return Admission.ACCEPTED
    }
    fun expire(now:Long):Int {
        val before=pending.size
        pending.removeAll{!fresh(it.issuedAt,now)}
        return before-pending.size
    }
    fun poll(now:Long):T? { expire(now);return pending.removeFirstOrNull()?.payload }
    fun nextExpiration():Long?=pending.minOfOrNull{it.issuedAt+SpellAudioEventGate.MAX_AGE_MS+1}
    fun clear():Int { val n=pending.size;pending.clear();return n }
}
