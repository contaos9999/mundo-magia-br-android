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
            val match=DuelResultRow(UUID.randomUUID().toString(),p,"virtual-bot","FIRST_WINS",1)
            dao.recordDuel(match)
            assertTrue(runCatching{dao.recordDuel(match)}.isFailure)
            val expected=progress(db,p)
            assertEquals(setOf("practice.first","practice.ten","school.first","adventure.first","game.first","duel.first","duel.win"),expected.medals.map{it.id}.toSet())
            assertTrue(progress(db,q).medals.isEmpty())
            val file=LocalBackup.export(db,pass)
            assertEquals(2,LocalBackup.restore(restored,file,pass))
            assertEquals(expected,progress(restored,p))
            assertTrue(runCatching{LocalBackup.restore(restored,file,pass)}.isFailure)
            assertEquals(expected,progress(restored,p))
            assertTrue(progress(restored,q).medals.isEmpty())
        }finally{pass.fill('\u0000');db.close();restored.close()}
        Unit
    }
}
