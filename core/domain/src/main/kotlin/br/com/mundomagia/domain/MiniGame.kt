package br.com.mundomagia.domain

enum class MiniGameKind { SPELL_QUIZ, MEMORY, MASTER_QUIZ }
data class MiniGameState(val round:Int,val correct:Int,val finished:Boolean,val paused:Boolean)
class MiniGame(private val kind:MiniGameKind,completedRounds:Int=0,paused:Boolean=false) {
    private val rounds=when(kind){
        MiniGameKind.SPELL_QUIZ->listOf(listOf("lumos","nox","accio"),listOf("reparo","protego","orchideous"),listOf("accio","nox","reparo"))
        MiniGameKind.MEMORY->listOf(listOf("lumos","nox"),listOf("accio","reparo","protego"),listOf("nox","lumos","orchideous","accio"))
        MiniGameKind.MASTER_QUIZ->listOf(listOf("nox","lumos","reparo"),listOf("protego","accio","nox"),listOf("orchideous","reparo","lumos"))
    }
    init { require(completedRounds in 0..rounds.size) }
    var state=MiniGameState(completedRounds,completedRounds,completedRounds==rounds.size,paused);private set
    private val input=mutableListOf<String>()
    fun pause(value:Boolean){state=state.copy(paused=value)}
    fun resetInput(){input.clear()}
    fun sequence()=rounds.getOrNull(state.round).orEmpty()
    fun question():String=when(kind){
        MiniGameKind.SPELL_QUIZ->listOf("Qual feitiço produz luz?","Qual feitiço restaura objetos?","Qual feitiço convoca objetos?").getOrNull(state.round).orEmpty()
        MiniGameKind.MASTER_QUIZ->listOf("Qual feitiço apaga a luz da varinha?","Qual feitiço cria proteção?","Qual feitiço conjura flores?").getOrNull(state.round).orEmpty()
        MiniGameKind.MEMORY->"Memorize a sequência."
    }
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
        fun unlocked(kind:MiniGameKind,progress:Map<MiniGameKind,Int>):Boolean=
            kind!=MiniGameKind.MASTER_QUIZ || (progress[MiniGameKind.MEMORY]==3 && progress[MiniGameKind.SPELL_QUIZ]==3)
    }
}
