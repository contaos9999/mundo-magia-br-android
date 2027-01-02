package br.com.mundomagia.domain

enum class DuelMove { ATTACK, DEFEND, REST }
enum class DuelOutcome { FIRST_WINS, SECOND_WINS, DRAW }
data class DuelFighter(val id:String,val life:Int=100,val shield:Boolean=false)
data class DuelState(val first:DuelFighter,val second:DuelFighter,val turn:Int=0,val outcome:DuelOutcome?=null)
data class DuelEvent(val eventId:String,val matchId:String,val playerId:String,val turn:Int,val move:DuelMove,val source:Source,val context:Context,val issuedAt:Long)
class VirtualDuel(val matchId:String,firstId:String,secondId:String,private val startedAt:Long){
    init{require(matchId.isNotBlank()&&firstId.isNotBlank()&&secondId.isNotBlank()&&firstId!=secondId&&startedAt>=0)}
    var state=DuelState(DuelFighter(firstId),DuelFighter(secondId));private set
    private val seen=mutableSetOf<String>()
    private var stopped=false
    private var boundAuthority:ProtectedSessionAuthority?=null
    private var boundContext:SecurityContext?=null
    private var localLease:ProtectedSessionAuthority.LocalDuelLease?=null
    private var lastAt=startedAt
    /** Only a duel that nobody plays ends by itself; thinking and passing the phone take as long as needed. */
    fun idle(now:Long)=now-lastAt>=IDLE_MS
    companion object {
        const val IDLE_MS=600_000L
        /** Local game only; never grants a physical or network capability. */
        fun authorized(matchId:String,firstId:String,secondId:String,startedAt:Long,
            authority:ProtectedSessionAuthority,context:SecurityContext?):VirtualDuel? =
            if(context?.profileId!=firstId)null else authority.openLocalDuel(context)?.let{lease->
                VirtualDuel(matchId,firstId,secondId,startedAt).also{
                    it.boundAuthority=authority;it.boundContext=context;it.localLease=lease
                }
            }
    }
    fun isAuthorized(authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean =
        authority.localDuelSimulation(localLease,context){!stopped&&boundAuthority===authority&&boundContext==context}?:false
    fun playAuthorized(e:DuelEvent,now:Long,authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean =
        authority.localDuelSimulation(localLease,context){
            boundAuthority===authority&&boundContext==context&&playInternal(e,now)
        }?:false
    fun stop(){stopped=true}
    fun actor()=if(state.turn%2==0)state.first.id else state.second.id
    fun play(e:DuelEvent,now:Long):Boolean = boundAuthority==null&&playInternal(e,now)
    private fun playInternal(e:DuelEvent,now:Long):Boolean {
        if(stopped||state.outcome!=null||now<startedAt||idle(now)||
            e.issuedAt !in startedAt..now||now-e.issuedAt>5000||e.matchId!=matchId||e.turn!=state.turn||
            e.playerId!=actor()||e.eventId.isBlank()||e.source!=Source.SIMULATED||e.context!=Context.GAME||!seen.add(e.eventId))return false
        val first=state.turn%2==0
        var active=if(first)state.first else state.second
        var opponent=if(first)state.second else state.first
        when(e.move){
            DuelMove.ATTACK->{opponent=opponent.copy(life=(opponent.life-if(opponent.shield)8 else 20).coerceAtLeast(0),shield=false)}
            DuelMove.DEFEND->{active=active.copy(shield=true)}
            DuelMove.REST->{active=active.copy(life=(active.life+10).coerceAtMost(100))}
        }
        val a=if(first)active else opponent;val b=if(first)opponent else active
        val turn=state.turn+1
        val outcome=when{
            a.life==0->DuelOutcome.SECOND_WINS
            b.life==0->DuelOutcome.FIRST_WINS
            turn>=20->when{a.life>b.life->DuelOutcome.FIRST_WINS;b.life>a.life->DuelOutcome.SECOND_WINS;else->DuelOutcome.DRAW}
            else->null
        }
        state=DuelState(a,b,turn,outcome);lastAt=now;return true
    }
    /** Each rival answers in a way that a child can learn to read. Same match, same answers: nothing is drawn at random. */
    fun botMove(rival:DuelRival=DuelRival.BALANCED):DuelMove{
        val first=actor()==state.first.id
        val me=if(first)state.first else state.second;val other=if(first)state.second else state.first
        val round=state.turn/2
        return when(rival){
            DuelRival.BALANCED->when{me.life<=25&&state.turn%3==0->DuelMove.REST;state.turn%5==0->DuelMove.DEFEND;else->DuelMove.ATTACK}
            DuelRival.FIRE->if(round%4==3)DuelMove.REST else DuelMove.ATTACK
            DuelRival.STONE->if(!me.shield&&round%2==0)DuelMove.DEFEND else DuelMove.ATTACK
            DuelRival.MOON->when{me.life<=60&&round%3==2->DuelMove.REST;other.shield&&!me.shield->DuelMove.DEFEND;else->DuelMove.ATTACK}
            DuelRival.STORM->when((matchId.hashCode() ushr 1)/(round+1)%5){0->DuelMove.DEFEND;1->DuelMove.REST;else->DuelMove.ATTACK}
        }
    }
}
/** The rivals who live in the castle. [BALANCED] is the former guardian, still used where nobody is chosen. */
enum class DuelRival(val title:String,val line:String){
    BALANCED("Guardião virtual","Treina com você"),
    FIRE("Ravi Brasa","Ataca quase sempre"),
    STONE("Clara Muralha","Vive atrás do escudo"),
    MOON("Téo Lunar","Espera, cura e volta"),
    STORM("Nina Trovoada","Ninguém sabe o que vem");
    companion object{val castle=listOf(FIRE,STONE,MOON,STORM)}
}
class VirtualDuelRanking {
    private val completed=mutableSetOf<String>()
    private val scores=mutableMapOf<String,Int>()
    fun record(game:VirtualDuel):Boolean{
        val result=game.state.outcome?:return false
        if(completed.size>=1000||!completed.add(game.matchId))return false
        fun add(id:String,points:Int){if(id!="virtual-bot")scores[id]=(scores[id]?:0)+points}
        when(result){DuelOutcome.FIRST_WINS->add(game.state.first.id,3);DuelOutcome.SECOND_WINS->add(game.state.second.id,3);DuelOutcome.DRAW->{add(game.state.first.id,1);add(game.state.second.id,1)}}
        return true
    }
    fun standings()=scores.toList().sortedWith(compareByDescending<Pair<String,Int>>{it.second}.thenBy{it.first})
}
