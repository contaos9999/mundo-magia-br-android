package br.com.mundomagia.domain

/** Proof of a finalized local gesture, created only inside the recognition domain.
 * It contains no transport grant, is not serializable, and cannot authorize an effect.
 * The same receipt may never start audio twice, even with a new playback controller.
 */
class GestureAudioReceipt internal constructor(
    val spellId:String,val eventId:String,val issuedAt:Long,
    val context:SecurityContext,private val owner:ProtectedSessionAuthority,
) {
    private var claimed=false
    internal fun matches(event:LocalTrainingSpellEvent):Boolean =
        spellId==event.spellId&&eventId==event.envelope.eventId&&issuedAt==event.envelope.monotonicTimeMs&&
            context.profileId==event.envelope.profileId&&context.generation==event.generation
    @Synchronized internal fun claim(authority:ProtectedSessionAuthority,now:Long):Boolean {
        if(claimed||authority!==owner||context.profileId.isNullOrBlank()||
            authority.decisionForLocalContext(context)!=PolicyDecision.LOCAL_ONLY||
            issuedAt<0||now<issuedAt||now-issuedAt>SpellAudioEventGate.MAX_AGE_MS||
            CanonicalSpell62.find(spellId)==null)return false
        claimed=true
        return true
    }
}
