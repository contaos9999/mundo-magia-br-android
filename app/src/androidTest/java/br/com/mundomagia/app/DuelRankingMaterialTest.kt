package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DuelRankingMaterialTest{
    @Test fun actualTournamentPersistsAndRejectsForgedOrRepeatedResults()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val name="rank-"+UUID.randomUUID()+".db"
        fun open()=Room.databaseBuilder(ctx,LocalDatabase::class.java,name).build()
        var db=open()
        val a="00000000-0000-4000-8000-000000000001"
        val b="00000000-0000-4000-8000-000000000002"
        val c="00000000-0000-4000-8000-000000000003"
        try{
            for((id,nickname) in listOf(a to "A",b to "B",c to "C"))db.dao().createProfile(ProfileRow(id,nickname,"RIGHT"))
            fun game(first:String,second:String,draw:Boolean=false):VirtualDuel{
                val g=VirtualDuel(UUID.randomUUID().toString(),first,second,1000)
                while(g.state.outcome==null){
                    val turn=g.state.turn
                    val move=if(draw)DuelMove.REST else if(turn%2==0)DuelMove.ATTACK else DuelMove.DEFEND
                    val event=DuelEvent(UUID.randomUUID().toString(),g.matchId,g.actor(),turn,move,Source.SIMULATED,br.com.mundomagia.domain.Context.GAME,1000L+turn)
                    assertTrue(g.play(event,1000L+turn))
                    assertFalse(g.play(event,1000L+turn))
                }
                assertEquals(if(draw)DuelOutcome.DRAW else DuelOutcome.FIRST_WINS,g.state.outcome)
                return g
            }
            val one=game(a,b)
            assertFalse(DuelResultStore.record(db,one,b,1000){true})
            assertFalse(DuelResultStore.record(db,one,a,1000){false})
            val incomplete=VirtualDuel(UUID.randomUUID().toString(),a,b,1000)
            assertFalse(DuelResultStore.record(db,incomplete,a,1000){true})
            assertTrue(DuelResultStore.record(db,one,a,1000){true})
            assertFalse(DuelResultStore.record(db,one,a,1000){true})
            val two=game(b,c)
            assertTrue(DuelResultStore.record(db,two,b,1001){true})
            val three=game(a,b,true)
            assertTrue(DuelResultStore.record(db,three,a,1002){true})
            val fake=game(a,"unknown-player")
            assertFalse(DuelResultStore.record(db,fake,a,1003){true})
            assertEquals(DuelRankings(listOf(a to 4,b to 4,c to 0), emptyList()), DuelResultStore.rankings(db))
            db.close();db=open()
            assertEquals(DuelRankings(listOf(a to 4,b to 4,c to 0), emptyList()), DuelResultStore.rankings(db))
            assertFalse(DuelResultStore.record(db,one,a,1004){true})
            assertEquals(3,db.dao().allDuels().size)
        }finally{db.close();ctx.deleteDatabase(name)}
        Unit
    }
}
