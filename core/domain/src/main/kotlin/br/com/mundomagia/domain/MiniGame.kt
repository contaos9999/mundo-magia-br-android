package br.com.mundomagia.domain

enum class MiniGameKind { SPELL_QUIZ, MEMORY }
data class MiniGameState(val round:Int,val correct:Int,val finished:Boolean,val paused:Boolean)
class MiniGame(private val kind:MiniGameKind) {
    private val rounds=when(kind){
        MiniGameKind.SPELL_QUIZ->listOf(listOf("lumos","nox","accio"),listOf("reparo","protego","orchideous"),listOf("accio","nox","reparo"))
        MiniGameKind.MEMORY->listOf(listOf("lumos","nox"),listOf("accio","reparo","protego"),listOf("nox","lumos","orchideous","accio"))
    }
    var state=MiniGameState(0,0,false,false);private set
    private var input=mutableListOf<String>()
    fun pause(value:Boolean){state=state.copy(paused=value)}
    fun resetInput(){input.clear()}
    fun sequence()=rounds.getOrNull(state.round).orEmpty()
    fun submit(answer:String):Boolean{
        if(state.paused||state.finished||SpellBook.byId(answer)==null)return false
        val expected=sequence()
        if(kind==MiniGameKind.SPELL_QUIZ){
            if(answer!=expected.first())return false
            complete();return true
        }
        if(answer!=expected[input.size]){input.clear();return false}
        input.add(answer)
        if(input.size==expected.size){input.clear();complete()}
        return true
    }
    private fun complete(){val next=state.round+1;state=state.copy(round=next,correct=state.correct+1,finished=next==rounds.size)}
}
