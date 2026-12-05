package br.com.mundomagia.domain

enum class PersonalEffect { STAR, SHIELD, FLOWER }
data class PersonalSpell(val id:String,val profileId:String,val name:String,val first:LabGesture,val second:LabGesture,val effect:PersonalEffect)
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
    fun valid(spell:PersonalSpell,existing:Collection<PersonalSpell>):Boolean{
        if(spell.profileId.isBlank()||spell.id.isBlank()||normalized(spell.name)==null||spell.first==spell.second)return false
        if(SpellBook.entries.any{conflicts(spell.name,it.name)})return false
        val same=existing.filter{it.profileId==spell.profileId&&it.id!=spell.id}
        return same.size<30&&same.none{conflicts(it.name,spell.name)||(it.first==spell.first&&it.second==spell.second)}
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
        if(source!=Source.SIMULATED||candidate.spellId!=expected.id||candidate.confidence !in 0.85..1.0){
            accepted=0;return false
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
    val accepted get()=practice.accepted
    val expected get()=practice.expected
    val complete get()=!closed&&practice.complete
    fun cancel(){closed=true}
    fun submit(candidate:Candidate,source:Source,now:Long,profile:String):Boolean{
        if(closed||profile!=spell.profileId||now<startedAt||now-startedAt>=120000){cancel();return false}
        return practice.submit(candidate,source)
    }
    /** Consume the proof exactly once, immediately before the transactional write. */
    fun consume(now:Long,profile:String):Boolean{
        if(closed||profile!=spell.profileId||now<startedAt||now-startedAt>=120000||!practice.complete){cancel();return false}
        closed=true;return true
    }
}
