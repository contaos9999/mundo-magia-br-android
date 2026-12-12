package br.com.mundomagia.domain

/** M14 -> M06/M07. Only the canonical spell or guide can enter this editorial route. */
data class SpeechPrompt(val contentId:String,val text:String,val schemaVersion:Int=VERSION){
    companion object { const val VERSION=1 }
    fun acceptedText():String?{
        if(schemaVersion!=VERSION)return null
        val id=contentId.substringAfter(':',"")
        val spell=SpellBook.byId(id)?:return null
        val expected=when(contentId.substringBefore(':')){
            "spell"->NarrationContent.spell(spell)
            "guide"->NarrationContent.guide(spell)
            else->return null
        }
        return text.takeIf{it==expected}
    }
}

/** M06 -> M07. SpellBook schema is versioned; guide version is independent. */
data class SpellCatalogDelivery(val spell:SpellEntry,val steps:List<LabGesture>,
    val schemaVersion:Int=SpellBook.schemaVersion,val guideVersion:Int=CatalogueGuides.version){
    fun compatible(expectedId:String):Boolean =
        schemaVersion==SpellBook.schemaVersion&&guideVersion==CatalogueGuides.version&&
        spell.id==expectedId&&SpellBook.byId(expectedId)==spell&&
        CatalogueGuides.entries[expectedId]==steps
}

/** M01 -> M07/M35. Profile selection, not an independent security grant.
 * Null profile ID is valid only for the application's global backup scope.
 */
data class ProfileContextDelivery(val profileId:String?,val generation:Int,val schemaVersion:Int=VERSION){
    companion object{
        const val VERSION=1
        fun from(authority:ProtectedSessionAuthority,original:SecurityContext?):ProfileContextDelivery?{
            if(original==null||authority.decisionForLocalContext(original)!=PolicyDecision.LOCAL_ONLY)return null
            return ProfileContextDelivery(original.profileId,original.generation)
        }
    }
    fun matches(original:SecurityContext?,requiredProfile:String?,allowGlobal:Boolean=false):Boolean =
        schemaVersion==VERSION&&original!=null&&generation==original.generation&&
        profileId==original.profileId&&profileId==requiredProfile&&
        (allowGlobal||!profileId.isNullOrBlank())
}

/** M15 -> M07: local gesture event; not usable for residential execution. */
data class LocalTrainingSpellEvent(val envelope:Envelope,val spellId:String,val generation:Int,val audioReceipt:GestureAudioReceipt?=null)
class LocalTrainingSpellConsumer(private val sessionId:String,private val profileId:String,
    private val options:Set<String>,private val original:SecurityContext,
    private val authority:ProtectedSessionAuthority){
    private var consumed=false
    fun consume(event:LocalTrainingSpellEvent?,now:Long):String?=authority.localSimulation(original){
        synchronized(this){
            val delivered=event?:return@synchronized ""
            val e=delivered.envelope
            if(consumed||e.schemaVersion!=1||e.sessionId!=sessionId||e.profileId!=profileId||
                original.profileId!=profileId||delivered.generation!=original.generation||
                e.source!=Source.SIMULATED||e.eventId.isBlank()||e.traceId.isBlank()||
                e.monotonicTimeMs<0||now<e.monotonicTimeMs||now-e.monotonicTimeMs>5000||
                delivered.spellId !in options||SpellBook.byId(delivered.spellId)==null||
                delivered.audioReceipt?.matches(delivered)==false)return@synchronized ""
            consumed=true
            delivered.spellId
        }
    }?.takeIf{it.isNotEmpty()}
}
