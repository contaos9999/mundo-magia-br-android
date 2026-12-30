package br.com.mundomagia.domain

enum class MiniGameKind { SPELL_QUIZ, MEMORY, MASTER_QUIZ }
data class MiniGameState(val round:Int,val correct:Int,val finished:Boolean,val paused:Boolean)
class MiniGame private constructor(private val kind:MiniGameKind,completedRounds:Int,paused:Boolean,replayRounds:List<List<String>>?) {
    /** The saved journey: always the same three rounds, so a stored round means the same thing forever. */
    constructor(kind:MiniGameKind,completedRounds:Int=0,paused:Boolean=false):this(kind,completedRounds,paused,null)
    private val rounds=replayRounds?:when(kind){
        MiniGameKind.SPELL_QUIZ->listOf(listOf("lumos","nox","accio"),listOf("reparo","protego","aguamenti"),listOf("accio","nox","reparo"))
        MiniGameKind.MEMORY->listOf(listOf("lumos","nox"),listOf("accio","reparo","protego"),listOf("nox","lumos","aguamenti","accio"))
        MiniGameKind.MASTER_QUIZ->listOf(listOf("nox","lumos","reparo"),listOf("protego","accio","nox"),listOf("aguamenti","reparo","lumos"))
    }
    init { require(completedRounds in 0..rounds.size) }
    var state=MiniGameState(completedRounds,completedRounds,completedRounds==rounds.size,paused);private set
    private val input=mutableListOf<String>()
    fun pause(value:Boolean){state=state.copy(paused=value)}
    fun resetInput(){input.clear()}
    fun sequence()=rounds.getOrNull(state.round).orEmpty()
    fun question():String=if(kind==MiniGameKind.MEMORY)"Memorize a sequência." else sequence().firstOrNull()?.let(questions::get).orEmpty()
    fun submitAuthorized(answer: String, profile: String, authority: ProtectedSessionAuthority, context: SecurityContext): Boolean? =
        if (context.profileId != profile) null else authority.localSimulation(context) { submit(answer) }

    fun submit(answer:String):Boolean{
        if(state.paused||state.finished||SpellBook.byId(answer)==null)return false
        val expected=sequence()
        if(kind!=MiniGameKind.MEMORY){
            if(answer!=expected.first())return false
            complete();return true
        }
        if(answer!=expected[input.size]){input.clear();return false}
        input.add(answer)
        if(input.size==expected.size){input.clear();complete()}
        return true
    }
    private fun complete(){val next=state.round+1;state=state.copy(round=next,correct=next,finished=next==rounds.size)}
    companion object {
        private val questions=linkedMapOf(
            "lumos" to "Qual feitiço produz luz?","reparo" to "Qual feitiço restaura objetos?","accio" to "Qual feitiço convoca objetos?",
            "nox" to "Qual feitiço apaga a luz da varinha?","protego" to "Qual feitiço cria proteção?","aguamenti" to "Qual feitiço conjura água?")
        /** The six spells of the games, in the order of the board. */
        val spells=listOf("lumos","nox","accio","reparo","protego","aguamenti")

        /** New rounds to play again after the challenge is complete. They are never stored. */
        fun replay(kind:MiniGameKind,random:kotlin.random.Random):MiniGame=MiniGame(kind,0,false,
            if(kind==MiniGameKind.MEMORY)(2..4).map{spells.shuffled(random).take(it)}
            else spells.shuffled(random).take(3).map{answer->listOf(answer)+(spells-answer).shuffled(random).take(2)})

        fun unlocked(kind:MiniGameKind,progress:Map<MiniGameKind,Int>):Boolean=
            kind!=MiniGameKind.MASTER_QUIZ || (progress[MiniGameKind.MEMORY]==3 && progress[MiniGameKind.SPELL_QUIZ]==3)
    }
}
