package br.com.mundomagia.domain

/** In-memory provenance only; neither a bearer credential nor a serialized event. */
internal class PhysicalGestureOrigin(
    val grant:ProtectedSessionAuthority.Grant,val target:String,val context:SecurityContext,
    val connection:Long,val modelScope:String,val modelVersion:Int,val marker:Any,
    val personalSpells:Map<String,PersonalSpell>?=null,
)

class PhysicalGestureIntent internal constructor(
    internal val origin:PhysicalGestureOrigin,val spellId:String,val issuedAt:Long,
    val audioReceipt:GestureAudioReceipt?=null,
) {
    val context:SecurityContext get()=origin.context
    val personalSpell:PersonalSpell? get()=origin.personalSpells?.get(spellId)
    fun matchesLink(context:SecurityContext?,connection:Long,modelScope:String,modelVersion:Int):Boolean =
        context==origin.context&&connection==origin.connection&&modelScope==origin.modelScope&&modelVersion==origin.modelVersion
    companion object { const val CONFIRM_MS=15_000L }
}
