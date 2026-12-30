package br.com.mundomagia.domain

enum class PersonalEffect { STAR, SHIELD, FLOWER }
data class PersonalSpell(val id:String,val profileId:String,val name:String,val first:LabGesture,val second:LabGesture,val effect:PersonalEffect)
/** Canonical M06 delivery, independently versioned from SecurityContext. */
data class PersonalConflictCatalogue(val schemaVersion:Int,val guideVersion:Int,
    val names:Map<String,String>,val guides:Map<String,List<LabGesture>>){
    companion object{
        fun canonical()=PersonalConflictCatalogue(SpellBook.schemaVersion,CatalogueGuides.version,
            SpellBook.entries.associate{it.id to it.name},CatalogueGuides.entries.mapValues{it.value.toList()})
    }
    fun compatible()=this==canonical()
}
object PersonalSpellRules{
    fun normalized(raw:String):String?{
        if(raw.length>80||raw.any{it.isISOControl()})return null
        val key=ClosedVocabulary.normalize(raw)
        return key.takeIf{it.length in 3..40&&it.matches(Regex("[a-z]+( [a-z]+)*"))}
    }
    private fun distance(a:String,b:String):Int{
        var prev=IntArray(b.length+1){it}
        for(i in a.indices){
            val next=IntArray(b.length+1);next[0]=i+1
            for(j in b.indices)next[j+1]=minOf(next[j]+1,prev[j+1]+1,prev[j]+if(a[i]==b[j])0 else 1)
            prev=next
        }
        return prev.last()
    }
    fun conflicts(a:String,b:String):Boolean{
        val x=normalized(a)?.replace(" ","")?:return true
        val y=normalized(b)?.replace(" ","")?:return true
        val limit=if(maxOf(x.length,y.length)>=8)2 else 1
        return distance(x,y)<=limit
    }
    private fun validStructure(spell:PersonalSpell,existing:Collection<PersonalSpell>):Boolean{
        if(spell.profileId.isBlank()||spell.id.isBlank()||normalized(spell.name)==null||spell.first==spell.second)return false
        val same=existing.filter{it.profileId==spell.profileId&&it.id!=spell.id}
        return same.size<30&&same.none{conflicts(it.name,spell.name)||(it.first==spell.first&&it.second==spell.second)}
    }
    fun valid(spell:PersonalSpell,existing:Collection<PersonalSpell>,catalogue:PersonalConflictCatalogue?=PersonalConflictCatalogue.canonical()):Boolean{
        if(catalogue?.compatible()!=true||!validStructure(spell,existing))return false
        if(spell.id in catalogue.names||spell.id in CanonicalSpell62.retiredIds||catalogue.names.values.any{conflicts(spell.name,it)}||
            Catalogue62Migration.retiredNames.any{conflicts(spell.name,it)}||listOf(spell.first,spell.second) in catalogue.guides.values)return false
        return true
    }
    /** A valid old personal row remains recoverable even if its name conflicts with a new canonical spell.
     * Storage compatibility does not authorize recognition or effect; callers use valid for active entries.
     */
    fun validStored(spell:PersonalSpell,existing:Collection<PersonalSpell>):Boolean{
        if(valid(spell,existing))return true
        return validStructure(spell,existing)&&spell.id !in Catalogue62Migration.historicalIds&&
            CanonicalSpell62.find(spell.id)==null&&Catalogue62Migration.historicalNames.none{conflicts(spell.name,it)}
    }
}
/** Two ordered distinct touch gestures, twice; never consumes physical or voice events. */
class PersonalSpellPractice(private val first:LabGesture,private val second:LabGesture,private val repetitions:Int=2){
    init{require(first!=second&&repetitions in 1..2)}
    var accepted=0;private set
    val complete get()=accepted==repetitions*2
    val expected get()=if(accepted%2==0)first else second
    fun submit(candidate:Candidate,source:Source):Boolean{
        if(complete)return false
        if(source!=Source.SIMULATED||!candidate.matches(expected,.85)){
            return false // A miss repeats only this movement; earlier hits stay.
        }
        accepted++;return true
    }
}

/** A completed enrollment is tied to one immutable draft, one profile and one bounded session. */
class PersonalEnrollment(
    val spell: PersonalSpell,
    private val startedAt: Long,
    val replaces: PersonalSpell? = null,
) {
    init {
        require(startedAt >= 0)
        require(replaces == null || (replaces.id == spell.id && replaces.profileId == spell.profileId))
    }
    private val practice=PersonalSpellPractice(spell.first,spell.second)
    private var closed=false
    private var completedAt:Long?=null
    val accepted get()=practice.accepted
    val expected get()=practice.expected
    val complete get()=!closed&&practice.complete
    fun cancel(){closed=true}
    fun submit(candidate:Candidate,source:Source,now:Long,profile:String):Boolean{
        if(closed||profile!=spell.profileId||now<startedAt||now-startedAt>=GestureSpellSession.TOUCH_SESSION_MS){cancel();return false}
        return practice.submit(candidate,source).also{if(practice.complete&&completedAt==null)completedAt=now}
    }
    /** Consume the proof exactly once, immediately before the transactional write. */
    fun consume(now:Long,profile:String):Boolean{
        // Drawing may take longer; the PIN authorization keeps its original two minutes, counted from the last trace.
        val finished=completedAt
        if(closed||profile!=spell.profileId||finished==null||now<finished||now-finished>=AUTHORIZATION_MS||!practice.complete){cancel();return false}
        closed=true;return true
    }
    companion object{const val AUTHORIZATION_MS=120_000L}
}

/** M15 -> M11, one local identification only. It cannot issue a physical grant. */
class PersonalTrainingSpellConsumer(private val sessionId:String,private val profile:String,
    private val selected:PersonalSpell,private val original:SecurityContext,private val authority:ProtectedSessionAuthority){
    private var consumed=false
    fun consume(event:LocalTrainingSpellEvent?,now:Long):PersonalVirtualConfirmation?=authority.localSimulation(original){
        synchronized(this){
            val delivered=event?:return@synchronized emptyList<PersonalVirtualConfirmation>()
            val e=delivered.envelope
            if(consumed||selected.profileId!=profile||original.profileId!=profile||
                !PersonalSpellRules.valid(selected,emptyList())||delivered.spellId!=selected.id||
                e.schemaVersion!=1||e.sessionId!=sessionId||e.profileId!=profile||e.source!=Source.SIMULATED||
                e.eventId.isBlank()||e.traceId.isBlank()||delivered.generation!=original.generation||
                e.monotonicTimeMs<0||now<e.monotonicTimeMs||now-e.monotonicTimeMs>5000)return@synchronized emptyList<PersonalVirtualConfirmation>()
            consumed=true
            listOf(PersonalVirtualConfirmation(selected.id,selected.effect))
        }
    }?.singleOrNull()
}
