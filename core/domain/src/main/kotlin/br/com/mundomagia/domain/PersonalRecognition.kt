package br.com.mundomagia.domain

object PersonalVocabulary{
    fun match(profile:String,spells:List<PersonalSpell>,spoken:String,confidence:Float?):PersonalSpell?{
        if(confidence==null||!confidence.isFinite()||confidence !in .90f..1f||spells.any{it.profileId!=profile}||
            spells.map{it.id}.distinct().size!=spells.size||spells.any{!PersonalSpellRules.valid(it,spells)})return null
        val normalized=PersonalSpellRules.normalized(spoken)?:return null
        return spells.singleOrNull{PersonalSpellRules.normalized(it.name)==normalized}
    }
}
enum class PersonalMode { TOUCH, VOICE, BOTH }
data class PersonalVirtualConfirmation(val spellId:String,val effect:PersonalEffect)
class PersonalRecognition(private val spell:PersonalSpell,private val mode:PersonalMode,private val started:Long){
    init{require(started>=0)}
    private val practice=PersonalSpellPractice(spell.first,spell.second,1)
    private var voiced=false
    private var closed=false
    val expected get()=practice.expected
    val gestures get()=practice.accepted
    fun cancel(){closed=true}
    private fun permitted(now:Long,profile:String,narrating:Boolean)=!closed&&!narrating&&profile==spell.profileId&&now>=started&&now-started<30000
    private fun result():PersonalVirtualConfirmation?{
        if((mode==PersonalMode.TOUCH&&practice.complete)||(mode==PersonalMode.VOICE&&voiced)||(mode==PersonalMode.BOTH&&practice.complete&&voiced)){
            closed=true;return PersonalVirtualConfirmation(spell.id,spell.effect)
        }
        return null
    }
    fun voice(recognized:PersonalSpell?,now:Long,profile:String,narrating:Boolean):PersonalVirtualConfirmation?{
        if(!permitted(now,profile,narrating)||mode==PersonalMode.TOUCH||recognized!=spell){cancel();return null}
        voiced=true;return result()
    }
    fun touch(candidate:Candidate,source:Source,now:Long,profile:String,narrating:Boolean):PersonalVirtualConfirmation?{
        if(!permitted(now,profile,narrating)||mode==PersonalMode.VOICE){cancel();return null}
        if(practice.complete)return null
        if(!practice.submit(candidate,source)){cancel();return null}
        return result()
    }
}

/** Optional model/vocabulary port: never registers an invalid or cross-profile provider snapshot.
 * Personal models produce virtual confirmations only; canonical and residential IDs stay separate.
 */
object PersonalModelPort{
    private fun validated(enabled:Boolean,profile:String,provided:List<PersonalSpell>?):List<PersonalSpell>?{
        if(!enabled||profile.isBlank())return null
        val result=PersonalCatalogue.compose(true,profile,"",provided)
        return result.entries.takeIf{result.available}
    }
    fun open(enabled:Boolean,profile:String,provided:List<PersonalSpell>?,id:String,mode:PersonalMode,started:Long):PersonalRecognition?{
        if(started<0)return null
        val spell=validated(enabled,profile,provided)?.singleOrNull{it.id==id}?:return null
        return PersonalRecognition(spell,mode,started)
    }
    fun voice(enabled:Boolean,profile:String,provided:List<PersonalSpell>?,spoken:String,confidence:Float?):PersonalSpell?{
        val rows=validated(enabled,profile,provided)?:return null
        return PersonalVocabulary.match(profile,rows,spoken,confidence)
    }
}
