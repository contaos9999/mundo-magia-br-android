package br.com.mundomagia.domain

/** Local output-only replay fence. Callers must first validate the original gesture and context.
 * A receipt carries no permission for any effect or device.
 */
class SpellAudioEventGate {
    private val seen=linkedMapOf<String,Long>()
    @Synchronized fun accept(receipt:GestureAudioReceipt,authority:ProtectedSessionAuthority,now:Long):CanonicalSpellRecord? {
        if(!receipt.claim(authority,now))return null
        return accept(receipt.spellId,receipt.eventId,receipt.issuedAt,now)
    }
    @Synchronized internal fun accept(spellId:String,eventId:String,issuedAt:Long,now:Long):CanonicalSpellRecord? {
        if(eventId.isBlank()||eventId.length>128||issuedAt<0||now<issuedAt||now-issuedAt>MAX_AGE_MS)return null
        val record=CanonicalSpell62.find(spellId)?:return null
        seen.entries.removeAll{now>=it.value&&now-it.value>60_000L}
        if(eventId in seen||seen.size>=1024)return null
        seen[eventId]=issuedAt
        return record
    }
    companion object { const val MAX_AGE_MS=1000L }
}
