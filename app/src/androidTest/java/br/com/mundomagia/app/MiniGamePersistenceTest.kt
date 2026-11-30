package br.com.mundomagia.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.MiniGame
import br.com.mundomagia.domain.MiniGameKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MiniGamePersistenceTest {
    @Test fun resumesAfterDatabaseReopenWithoutDuplicateRounds()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val name="mini-game-test.db"
        ctx.deleteDatabase(name)
        fun open()=Room.databaseBuilder(ctx,LocalDatabase::class.java,name).build()
        try{
            val db=open()
            try{
                val dao=db.dao()
                dao.createProfile(ProfileRow("p","Aprendiz","RIGHT"))
                dao.createProfile(ProfileRow("q","Outro","LEFT"))
                val game=MiniGame(MiniGameKind.MEMORY)
                game.sequence().forEach{assertTrue(game.submit(it))}
                game.pause(true)
                dao.saveMiniGame(MiniGameProgressRow("p","MEMORY",game.state.round,game.state.paused))
            }finally{db.close()}
            val reopened=open()
            try{
                val dao=reopened.dao()
                val row=dao.miniGames("p").single()
                val game=MiniGame(MiniGameKind.valueOf(row.kind),row.rounds,row.paused)
                assertTrue(game.state.paused)
                assertFalse(game.submit("accio"))
                game.pause(false)
                game.sequence().forEach{assertTrue(game.submit(it))}
                assertEquals(2,game.state.correct)
                val saved=MiniGameProgressRow("p","MEMORY",game.state.round,false)
                dao.saveMiniGame(saved);dao.saveMiniGame(saved)
                assertEquals(saved,dao.miniGames("p").single())
                assertTrue(dao.miniGames("q").isEmpty())
            }finally{reopened.close()}
        }finally{ctx.deleteDatabase(name)}
        Unit
    }
}
