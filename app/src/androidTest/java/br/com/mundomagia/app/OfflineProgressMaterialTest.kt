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
class OfflineProgressMaterialTest{
    @Test fun realGamesUnlockPersistAndRejectPausedOrRepeatedProgress()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val name="offline-games-"+UUID.randomUUID()+".db"
        val p=UUID.randomUUID().toString()
        fun open()=Room.databaseBuilder(ctx,LocalDatabase::class.java,name).build()
        var db=open()
        try{
            db.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"))
            assertFalse(MiniGameProgressRepository.persist(db,p,MiniGameKind.MASTER_QUIZ,null,MiniGame(MiniGameKind.MASTER_QUIZ).state))
            for(kind in listOf(MiniGameKind.MEMORY,MiniGameKind.SPELL_QUIZ,MiniGameKind.MASTER_QUIZ)){
                var game=MiniGame(kind);var prior:MiniGameProgressRow?=null
                fun row()=MiniGameProgressRow(p,kind.name,game.state.round,game.state.paused)
                repeat(3){
                    val expected=game.sequence().toList()
                    val wrong=SpellBook.entries.first{it.id !in expected}.id
                    assertFalse(game.submit(wrong));assertEquals(it,game.state.round)
                    game.pause(true);assertTrue(MiniGameProgressRepository.persist(db,p,kind,prior,game.state));prior=row()
                    db.close();db=open()
                    val loaded=db.dao().miniGames(p).single{it.kind==kind.name}
                    game=MiniGame(kind,loaded.rounds,loaded.paused)
                    assertFalse(game.submit(expected.first()));assertEquals(it,game.state.round)
                    game.pause(false);assertTrue(MiniGameProgressRepository.persist(db,p,kind,prior,game.state));prior=row()
                    val answers=if(kind==MiniGameKind.MEMORY)expected else expected.take(1)
                    answers.forEach{answer->assertTrue(game.submit(answer))}
                    val old=prior
                    assertTrue(MiniGameProgressRepository.persist(db,p,kind,old,game.state));prior=row()
                    assertFalse(MiniGameProgressRepository.persist(db,p,kind,old,game.state))
                    assertEquals(it+1,game.state.correct)
                }
                assertTrue(game.state.finished)
            }
            db.close();db=open()
            assertEquals(3,db.dao().miniGames(p).size)
            assertTrue(db.dao().miniGames(p).all{it.rounds==3})
        }finally{db.close();ctx.deleteDatabase(name)}
        Unit
    }
    @Test fun localAdventureCompletesWithoutGrantAndRejectsForeignOrRevokedProgress()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        val name="adventure-context-"+UUID.randomUUID()+".db"
        fun open()=Room.databaseBuilder(ctx,LocalDatabase::class.java,name).build()
        var db=open()
        val a=ProtectedSessionAuthority{1000L}
        try{
            db.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"))
            db.dao().createProfile(ProfileRow(q,"Outro","LEFT"))
            a.bindProfile(p)
            val original=a.securityContext()
            val story=AdventureBook.stories.first()
            var run=AdventureRun(story)
            var prior:AdventureSave?=null
            run.choose(0)
            val first=run.save()
            for(bad in listOf(null,original.copy(schemaVersion=0),original.copy(schemaVersion=2),
                original.copy(generation=-1),original.copy(profileId=q))){
                assertFalse(AdventureProgress.persistAuthorized(db,p,null,first,a,bad))
                assertNull(db.dao().adventure(p,story.id))
            }
            assertFalse(AdventureProgress.persistAuthorized(db,q,null,first,a,original))
            assertNull(db.dao().adventure(q,story.id))
            assertEquals(PolicyDecision.LOCAL_ONLY,a.decisionForLocalContext(original))
            assertFalse(a.allows(null,ProtectedScope.RESIDENTIAL_SCENE,"fixture"))
            assertTrue(AdventureProgress.persistAuthorized(db,p,null,first,a,original))
            prior=first
            a.revokeAll()
            run.choose(0)
            val second=run.save()
            assertFalse(AdventureProgress.persistAuthorized(db,p,prior,second,a,original))
            assertEquals(prior,AdventureProgress.checked(checkNotNull(db.dao().adventure(p,story.id))))
            val refreshed=a.securityContext()
            assertTrue(AdventureProgress.persistAuthorized(db,p,prior,second,a,refreshed))
            prior=second
            db.close();db=open()
            run=AdventureRun(story,AdventureProgress.checked(checkNotNull(db.dao().adventure(p,story.id))))
            run.choose(0)
            val changed=run.save()
            assertTrue(AdventureProgress.persistAuthorized(db,p,prior,changed,a,refreshed))
            assertTrue(db.dao().deeds(p).isEmpty())
            prior=changed
            run.choose(0)
            assertTrue(run.node.complete)
            val completed=run.save()
            assertTrue(AdventureProgress.persistAuthorized(db,p,prior,completed,a,refreshed))
            assertEquals("end",db.dao().adventure(p,story.id)?.node)
            assertNull(db.dao().adventure(q,story.id))
            assertFalse(a.allows(null,ProtectedScope.RESIDENTIAL_SCENE,"fixture"))
        }finally{a.revokeAll();db.close();ctx.deleteDatabase(name)}
        Unit
    }
    @Test fun alternateAdventureEndingsPersistAndLocalModeCompletes()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val name="offline-adventures-"+UUID.randomUUID()+".db"
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        fun open()=Room.databaseBuilder(ctx,LocalDatabase::class.java,name).build()
        var db=open()
        try{
            db.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"));db.dao().createProfile(ProfileRow(q,"Outro","LEFT"))
            for(story in AdventureBook.stories){
                for((id,branch) in listOf(p to 0,q to 1)){
                    var run=AdventureRun(story);var prior:AdventureSave?=null
                    while(!run.node.complete){
                        // The two doors of the beginning and of the end; in between the right answer is the first.
                        val at=run.node;run.choose(if(at.id=="start"||at.id=="after")branch else 0);assertNotEquals(at.id,run.node.id);val next=run.save()
                        assertTrue(AdventureProgress.persist(db,id,prior,next));prior=next
                        db.close();db=open()
                        val stored=checkNotNull(db.dao().adventure(id,story.id))
                        run=AdventureRun(story,AdventureProgress.checked(stored))
                    }
                    assertTrue(run.node.complete)
                    assertEquals(if(branch==0)"end" else "end_alt",run.node.id)
                }
            }
            val facts=db.dao().allAdventures()
            assertEquals(32,facts.size)
            assertEquals(16,facts.count{it.profileId==p&&it.node=="end"})
            assertEquals(16,facts.count{it.profileId==q&&it.node=="end_alt"})
            assertEquals(16,db.dao().deeds(p).count{it.deed.endsWith(":end")})
        }finally{db.close();ctx.deleteDatabase(name)}
        Unit
    }
}
