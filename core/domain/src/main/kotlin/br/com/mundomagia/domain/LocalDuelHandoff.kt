package br.com.mundomagia.domain

/** Explicit shared-device turn handoff, not authentication of a person's physical identity. */
class LocalDuelHandoff(private val matchId:String){
    private var accepted:Pair<String,Int>?=null
    private var closed=false
    fun confirm(game:VirtualDuel,profile:String,turn:Int):Boolean{
        if(closed||game.matchId!=matchId||game.state.outcome!=null||game.actor()!=profile||profile=="virtual-bot"||game.state.turn!=turn)return false
        accepted=profile to turn
        return true
    }
    fun consume(game:VirtualDuel,profile:String,turn:Int):Boolean{
        if(closed||game.matchId!=matchId||game.state.outcome!=null||game.actor()!=profile||game.state.turn!=turn||accepted!=(profile to turn))return false
        accepted=null;return true
    }
    fun stop(){closed=true;accepted=null}
}
