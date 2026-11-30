package br.com.mundomagia.domain

enum class Difficulty { BASIC, INTERMEDIATE }
data class SpellEntry(val id:String,val name:String,val meaning:String,val difficulty:Difficulty)
object SpellBook {
    const val schemaVersion=2
    // Original editorial summaries, not official pronunciation or gesture specifications.
    val entries=listOf(
        SpellEntry("lumos","Lumos","Produz luz na ponta da varinha.",Difficulty.BASIC),
        SpellEntry("nox","Nox","Apaga a luz da varinha.",Difficulty.BASIC),
        SpellEntry("accio","Accio","Convoca um objeto.",Difficulty.BASIC),
        SpellEntry("alohomora","Alohomora","Abre fechaduras no universo fictício.",Difficulty.BASIC),
        SpellEntry("wingardium_leviosa","Wingardium Leviosa","Faz objetos levitarem na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("expecto_patronum","Expecto Patronum","Conjura um Patrono protetor na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("aguamenti","Aguamenti","Conjura água.",Difficulty.BASIC),
        SpellEntry("ascendio","Ascendio","Impulsiona o conjurador para cima.",Difficulty.INTERMEDIATE),
        SpellEntry("avis","Avis","Conjura pássaros.",Difficulty.INTERMEDIATE),
        SpellEntry("aparecium","Aparecium","Revela escrita invisível.",Difficulty.BASIC),
        SpellEntry("arresto_momentum","Arresto Momentum","Reduz a velocidade de um movimento ou queda.",Difficulty.INTERMEDIATE),
        SpellEntry("bombarda","Bombarda","Provoca uma explosão fictícia.",Difficulty.INTERMEDIATE),
        SpellEntry("brackium_emendo","Brackium Emendo","Feitiço fictício relacionado a ossos.",Difficulty.INTERMEDIATE),
        SpellEntry("cistem_aperio","Cistem Aperio","Abre um recipiente na ficção.",Difficulty.BASIC),
        SpellEntry("colloportus","Colloportus","Fecha magicamente uma passagem.",Difficulty.BASIC),
        SpellEntry("confundo","Confundo","Confunde o alvo na narrativa.",Difficulty.INTERMEDIATE),
        SpellEntry("confringo","Confringo","Provoca ruptura explosiva na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("defodio","Defodio","Escava ou abre sulcos.",Difficulty.INTERMEDIATE),
        SpellEntry("deletrius","Deletrius","Dissipa a imagem de um feitiço anterior.",Difficulty.INTERMEDIATE),
        SpellEntry("densaugeo","Densaugeo","Faz os dentes crescerem na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("depulso","Depulso","Afasta um objeto.",Difficulty.BASIC),
        SpellEntry("descendo","Descendo","Faz um objeto descer.",Difficulty.BASIC),
        SpellEntry("diffindo","Diffindo","Corta materiais na narrativa.",Difficulty.INTERMEDIATE),
        SpellEntry("dissendium","Dissendium","Abre uma passagem secreta fictícia.",Difficulty.INTERMEDIATE),
        SpellEntry("duro","Duro","Endurece um objeto.",Difficulty.BASIC),
        SpellEntry("engorgio","Engorgio","Aumenta o tamanho do alvo.",Difficulty.BASIC),
        SpellEntry("episkey","Episkey","Feitiço fictício de reparação de ferimentos leves.",Difficulty.INTERMEDIATE),
        SpellEntry("erecto","Erecto","Ergue uma estrutura.",Difficulty.BASIC),
        SpellEntry("evanesco","Evanesco","Faz um objeto desaparecer.",Difficulty.INTERMEDIATE),
        SpellEntry("expelliarmus","Expelliarmus","Desarma o oponente no universo fictício.",Difficulty.BASIC),
        SpellEntry("expulso","Expulso","Provoca uma explosão na narrativa.",Difficulty.INTERMEDIATE),
        SpellEntry("ferula","Ferula","Conjura talas e ataduras na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("finite_incantatem","Finite Incantatem","Encerra determinados encantamentos.",Difficulty.BASIC),
        SpellEntry("flagrate","Flagrate","Desenha marcas luminosas na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("furnunculus","Furnunculus","Provoca furúnculos no universo fictício.",Difficulty.INTERMEDIATE),
        SpellEntry("geminio","Geminio","Duplica um objeto.",Difficulty.BASIC),
        SpellEntry("glisseo","Glisseo","Transforma degraus em uma superfície lisa.",Difficulty.INTERMEDIATE),
        SpellEntry("homenum_revelio","Homenum Revelio","Detecta a presença de pessoas na narrativa.",Difficulty.INTERMEDIATE),
        SpellEntry("immobulus","Immobulus","Imobiliza o alvo fictício.",Difficulty.INTERMEDIATE),
        SpellEntry("impedimenta","Impedimenta","Dificulta o movimento do alvo.",Difficulty.INTERMEDIATE),
        SpellEntry("impervius","Impervius","Torna uma superfície repelente à água.",Difficulty.BASIC),
        SpellEntry("incendio","Incendio","Conjura fogo na ficção; sem ação física no aplicativo.",Difficulty.INTERMEDIATE),
        SpellEntry("locomotor","Locomotor","Move um objeto na narrativa.",Difficulty.BASIC),
        SpellEntry("muffliato","Muffliato","Abafa sons ao redor na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("obliviate","Obliviate","Altera memórias no universo fictício.",Difficulty.INTERMEDIATE),
        SpellEntry("obscuro","Obscuro","Cobre os olhos do alvo na narrativa.",Difficulty.INTERMEDIATE),
        SpellEntry("oppugno","Oppugno","Direciona criaturas ou objetos na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("orchideous","Orchideous","Conjura flores.",Difficulty.BASIC),
        SpellEntry("petrificus_totalus","Petrificus Totalus","Imobiliza o corpo do alvo na ficção.",Difficulty.INTERMEDIATE),
        SpellEntry("protego","Protego","Cria um escudo protetor fictício.",Difficulty.BASIC),
        SpellEntry("reducio","Reducio","Diminui o tamanho do alvo.",Difficulty.BASIC),
        SpellEntry("reparo","Reparo","Restaura objetos quebrados.",Difficulty.BASIC)
    )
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
