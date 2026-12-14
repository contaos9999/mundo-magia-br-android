package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CompanionProgressTest{
    @Test fun profileRewardsRecomputedExactlyAfterEncryptedBackup()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val restored=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        val pass="senha local teste aurora".toCharArray()
        try{
            val dao=db.dao()
            dao.createProfile(ProfileRow(p,"Aprendiz","RIGHT"));dao.createProfile(ProfileRow(q,"Outro","LEFT"))
            suspend fun progress(database:LocalDatabase,id:String)=CompanionRewards.evaluate(checkNotNull(database.dao().companionFacts(id).first()))
            assertTrue(progress(db,p).medals.isEmpty())
            repeat(10){dao.recordAttempt(PracticeRow(UUID.randomUUID().toString(),p,LabGesture.UP.id,true,true,it.toLong()))}
            dao.recordSchoolCredit(SchoolCreditRow(p,"year1-light",SchoolBook.rulesVersion,1))
            dao.saveAdventure(AdventureProgressRow(p,"library",1,"end",false))
            dao.saveMiniGame(MiniGameProgressRow(p,"MEMORY",3,false))
            val match=DuelResultRow(UUID.randomUUID().toString(),p,"virtual-bot","FIRST_WINS",1,confirmedLocally=true)
            dao.recordDuel(match)
            assertTrue(runCatching{dao.recordDuel(match)}.isFailure)
            val expected=progress(db,p)
            assertEquals(setOf("practice.first","practice.ten","school.first","adventure.first","game.first","duel.first","duel.win"),expected.medals.map{it.id}.toSet())
            assertTrue(progress(db,q).medals.isEmpty())
            assertEquals(DuelRankings(listOf(p to 3), emptyList()), DuelResultStore.rankings(db))
            val file=LocalBackup.export(db,pass)
            assertEquals(2,LocalBackup.restore(restored,file,pass))
            val archived = progress(restored, p)
            val duelMedals = setOf("duel.first", "duel.win")
            assertEquals(expected.medals.map { it.id }.toSet() - duelMedals, archived.medals.map { it.id }.toSet())
            assertEquals(duelMedals, archived.archivedMedals.map { it.id }.toSet())
            assertEquals(match.copy(confirmedLocally=false), restored.dao().allDuels().single())
            assertEquals(DuelRankings(emptyList(), listOf(p to 3)), DuelResultStore.rankings(restored))
            assertTrue(runCatching{LocalBackup.restore(restored,file,pass)}.isFailure)
            assertEquals(archived,progress(restored,p))
            assertTrue(progress(restored,q).medals.isEmpty())
            assertTrue(progress(restored,q).archivedMedals.isEmpty())
        }finally{pass.fill('\u0000');db.close();restored.close()}
        Unit
    }
}
