package br.com.mundomagia.domain

enum class Difficulty { BASIC, INTERMEDIATE }
data class SpellEntry(val id:String,val name:String,val meaning:String,val difficulty:Difficulty)
object SpellBook {
    const val schemaVersion=3
    val entries=CanonicalSpell62.records.map{it.spell}
    fun byId(id:String)=entries.firstOrNull{it.id==id}
    fun search(query:String,difficulty:Difficulty?=null):List<SpellEntry> {
        val q=ClosedVocabulary.normalize(query.take(80))
        return entries.filter{(difficulty==null||it.difficulty==difficulty)&&(ClosedVocabulary.normalize(it.name).contains(q)||ClosedVocabulary.normalize(it.meaning).contains(q))}
    }
}
enum class Modality { VOICE, MOTION }
data class RecognitionCandidate(val modality:Modality,val spellId:String,val profileId:String,val sessionId:String,val source:Source,val confidence:Double,val timestamp:Long)
data class TrainingContext(val profileId:String,val sessionId:String,val source:Source,val startedAt:Long,val expiresAt:Long)
class CandidateFusion(private val windowMs:Long=1500) {
    init{require(windowMs in 100..3000)}
    private val consumed=mutableSetOf<Pair<String,String>>()
    private var activeContext:TrainingContext?=null
    fun open(context:TrainingContext){require(context.profileId.isNotBlank()&&context.sessionId.isNotBlank()&&context.startedAt>=0&&context.expiresAt>context.startedAt);activeContext=context;consumed.clear()}
    fun close(){activeContext=null;consumed.clear()}
    fun reconcile(a:RecognitionCandidate,b:RecognitionCandidate,now:Long,narrationActive:Boolean):String? {
        val c=activeContext?:return null
        if(narrationActive||now !in c.startedAt until c.expiresAt || a.modality==b.modality || a.spellId!=b.spellId ||
            SpellBook.entries.none{it.id==a.spellId})return null
        if(listOf(a,b).any{it.profileId!=c.profileId||it.sessionId!=c.sessionId||it.source!=c.source||
                it.confidence !in 0.85..1.0||it.timestamp !in c.startedAt..now||now-it.timestamp>windowMs})return null
        if(kotlin.math.abs(a.timestamp-b.timestamp)>windowMs)return null
        // Training only: no physical intent is produced, one match per spell/session.
        if(consumed.size>=SpellBook.entries.size)return null
        return if(consumed.add(c.sessionId to a.spellId))a.spellId else null
    }
}
object ProfileRules {
    fun normalizeNickname(raw:String):String?=raw.trim().takeIf{it.length in 1..30 && it.none{c->c.isISOControl()}}
    fun validHandedness(value:String)=value in setOf("RIGHT","LEFT")
}
