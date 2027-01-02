package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class VirtualDuelTest {
 @Test fun rejectsWrongTurnReplayAndPhysicalSource(){
   val g=VirtualDuel("m","a","b",100)
   val e=DuelEvent("1","m","a",0,DuelMove.DEFEND,Source.SIMULATED,Context.GAME,100)
   assertFalse(g.play(e.copy(source=Source.REAL),101));assertFalse(g.play(e.copy(context=Context.LAB),101))
   assertFalse(g.play(e.copy(playerId="b"),101));assertTrue(g.play(e,101))
   assertFalse(g.play(e,102));assertTrue(g.play(e.copy(eventId="2",playerId="b",turn=1,move=DuelMove.ATTACK),102))
   assertEquals(92,g.state.first.life);assertFalse(g.state.first.shield)
   assertFalse(g.play(e.copy(eventId="3",turn=2),6000));g.stop()
   assertFalse(g.play(e.copy(eventId="4",turn=2,issuedAt=6001),6001))
 }
 @Test fun centralLocalDuelRejectsMissingForeignAndRevokedContextsWithoutMutation(){
   val a=ProtectedSessionAuthority{100L};a.bindProfile("a");val ctx=a.securityContext()
   assertNull(VirtualDuel.authorized("m","a","b",100,a,null))
   assertNull(VirtualDuel.authorized("m","b","a",100,a,ctx))
   assertNull(VirtualDuel.authorized("m","a","b",100,a,ctx.copy(schemaVersion=2)))
   val g=assertNotNull(VirtualDuel.authorized("m","a","b",100,a,ctx))
   val e=DuelEvent("1","m","a",0,DuelMove.ATTACK,Source.SIMULATED,Context.GAME,100)
   val foreign=ProtectedSessionAuthority{100L};foreign.bindProfile("a")
   assertEquals(ctx,foreign.securityContext())
   val initial=g.state
   assertFalse(g.play(e,101))
   assertFalse(g.playAuthorized(e,101,foreign,ctx))
   for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(generation=-1),ctx.copy(profileId="b"))){
       assertFalse(g.playAuthorized(e,101,a,bad));assertFalse(g.isAuthorized(a,bad))
   }
   assertFalse(g.playAuthorized(e.copy(source=Source.REAL),101,a,ctx))
   assertEquals(initial,g.state)
   assertTrue(g.playAuthorized(e,101,a,ctx))
   assertEquals(80,g.state.second.life)
   assertFalse(a.allows(null,ProtectedScope.TV_POWER,"target"))
   val turn=e.copy(eventId="2",playerId="b",turn=1)
   val after=g.state;a.revokeAll()
   assertFalse(g.playAuthorized(turn,101,a,ctx))
   assertFalse(g.playAuthorized(turn,101,a,a.securityContext()))
   assertFalse(g.isAuthorized(a,ctx));assertEquals(after,g.state)
   val fresh=assertNotNull(VirtualDuel.authorized("new","a","b",100,a,a.securityContext()))
   a.bindProfile("b");assertFalse(fresh.isAuthorized(a,a.securityContext()))
 }
 @Test fun displayLossKeepsLocalDuelButNeverRevivesTransportOrEmergencyStoppedSession(){
   val a=ProtectedSessionAuthority{100L};a.bindProfile("a");val original=a.securityContext()
   val g=assertNotNull(VirtualDuel.authorized("m","a","b",100,a,original))
   fun turn(id:String)=DuelEvent(id,"m",g.actor(),g.state.turn,DuelMove.DEFEND,Source.SIMULATED,Context.GAME,100)
   for(scope in listOf(ProtectedScope.TV_LAN_DISPLAY,ProtectedScope.CAST_DISPLAY,ProtectedScope.TV_EXTERNAL_DISPLAY)){
       val epoch=a.generation();val grant=assertNotNull(a.issue(epoch,scope,"display",true,true))
       var cancelled=0
       val watch=assertNotNull(a.watchRevocation(grant,scope,"display"){cancelled++})
       val before=g.state;a.revoke(grant);watch.close()
       assertEquals(1,cancelled)
       assertFalse(a.allows(grant,scope,"display"))
       assertFalse(a.dispatch(grant,scope,"display"){fail("revoked display dispatched")})
       assertNull(a.issue(epoch,scope,"display",true,true))
       assertNull(VirtualDuel.authorized("old","a","b",100,a,original))
       assertEquals(PolicyDecision.STALE_CONTEXT,a.decisionForLocalContext(original))
       assertTrue(g.isAuthorized(a,original))
       assertFalse(g.isAuthorized(a,a.securityContext()))
       assertEquals(before,g.state)
       assertTrue(g.playAuthorized(turn(scope.name),101,a,original))
   }
   val other=assertNotNull(a.issue(a.generation(),ProtectedScope.TV_POWER,"target",true,true))
   a.revoke(other)
   assertFalse(g.isAuthorized(a,original))
   val freshContext=a.securityContext()
   val fresh=assertNotNull(VirtualDuel.authorized("fresh","a","b",100,a,freshContext))
   val display=assertNotNull(a.issue(a.generation(),ProtectedScope.CAST_DISPLAY,"display",true,true))
   a.revoke(display);assertTrue(fresh.isAuthorized(a,freshContext))
   a.revokeAll();assertFalse(fresh.isAuthorized(a,freshContext))
   val nextContext=a.securityContext()
   val next=assertNotNull(VirtualDuel.authorized("next","a","b",100,a,nextContext))
   a.bindProfile("b");assertFalse(next.isAuthorized(a,nextContext))
 }
 @Test fun thePictureOnTheTvLastsAsLongAsTheDuelOnTwoPhones(){
   for(tv in listOf(ProtectedScope.TV_LAN_DISPLAY,ProtectedScope.CAST_DISPLAY,ProtectedScope.TV_EXTERNAL_DISPLAY))
       assertTrue(tv.maximumMs>=ProtectedScope.LAN_DUEL.maximumMs,tv.name)
 }
 @Test fun aLongDuelGoesOnAndOnlyAnIdleOneEnds(){
   val g=VirtualDuel("m","a","b",100);var now=100L
   fun play(wait:Long):Boolean{now+=wait;return g.play(DuelEvent("e$now","m",g.actor(),g.state.turn,DuelMove.DEFEND,Source.SIMULATED,Context.GAME,now),now)}
   repeat(8){assertTrue(play(120_000),"jogada $it")}
   assertTrue(now>300_000);assertFalse(g.idle(now+VirtualDuel.IDLE_MS-1));assertTrue(g.idle(now+VirtualDuel.IDLE_MS))
   val before=g.state;assertFalse(play(VirtualDuel.IDLE_MS));assertEquals(before,g.state)
 }
 @Test fun deterministicCompletionAndRankingDedup(){
   val g=VirtualDuel("m","a","virtual-bot",100);val ranking=VirtualDuelRanking()
   assertFalse(ranking.record(g))
   while(g.state.outcome==null){val i=g.state.turn;assertTrue(g.play(DuelEvent("e"+i,"m",g.actor(),i,if(i%2==0)DuelMove.ATTACK else DuelMove.REST,Source.SIMULATED,Context.GAME,100+i.toLong()),100+i.toLong()))}
   assertEquals(DuelOutcome.FIRST_WINS,g.state.outcome);assertTrue(ranking.record(g));assertFalse(ranking.record(g));assertEquals(listOf("a" to 3),ranking.standings())
 }
    @Test fun eachRivalHasItsOwnWayAndCanBeBeaten(){
        fun play(rival:DuelRival,match:String,child:(DuelState)->DuelMove):Pair<DuelOutcome,List<DuelMove>>{
            val game=VirtualDuel(match,"child","virtual-bot",0);val answers=mutableListOf<DuelMove>()
            while(game.state.outcome==null){
                val move=if(game.actor()=="child")child(game.state) else game.botMove(rival).also{answers+=it}
                assertTrue(game.play(DuelEvent(match+game.state.turn,match,game.actor(),game.state.turn,move,Source.SIMULATED,Context.GAME,1),1))
            }
            return checkNotNull(game.state.outcome) to answers
        }
        val ways=DuelRival.castle.associateWith{play(it,"match-1"){DuelMove.ATTACK}.second}
        assertEquals(4,ways.values.toSet().size)
        for(rival in DuelRival.castle){
            val moves=listOf<(DuelState)->DuelMove>({DuelMove.ATTACK},{s->if(s.turn%4==2)DuelMove.DEFEND else DuelMove.ATTACK})
            assertTrue(moves.any{play(rival,"match-1",it).first==DuelOutcome.FIRST_WINS},rival.name)
            assertNotEquals(DuelOutcome.FIRST_WINS,play(rival,"match-1"){DuelMove.REST}.first,rival.name)
            assertEquals(play(rival,"match-1"){DuelMove.ATTACK},play(rival,"match-1"){DuelMove.ATTACK})
        }
    }
}
