package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import br.com.mundomagia.domain.ProtectedSessionAuthority
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LocalBackupTest {
 @Test fun m35BackupConsumesVersionedContextBeforeRealEncryptedExportAndRestore()=runBlocking{
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val from=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
    val to=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
    val id=UUID.randomUUID().toString()
    val pass="senha longa de teste".toCharArray()
    val a=ProtectedSessionAuthority{1000L}
    try{
        from.dao().createProfile(ProfileRow(id,"Aprendiz","LEFT"))
        a.bindProfile(id)
        val current=a.securityContext()
        val encrypted=checkNotNull(LocalBackup.exportAuthorized(from,pass,a,current))
        try{
            for(bad in listOf(null,current.copy(schemaVersion=0),current.copy(schemaVersion=2),current.copy(generation=-1),current.copy(profileId="other"))){
                assertNull(LocalBackup.exportAuthorized(from,pass,a,bad))
                assertNull(LocalBackup.restoreAuthorized(to,encrypted,pass,a,bad))
                assertTrue(to.dao().profiles().isEmpty())
            }
            a.revokeAll()
            assertNull(LocalBackup.exportAuthorized(from,pass,a,current))
            assertNull(LocalBackup.restoreAuthorized(to,encrypted,pass,a,current))
            assertTrue(to.dao().profiles().isEmpty())
            assertEquals(1,LocalBackup.restoreAuthorized(to,encrypted,pass,a,a.securityContext()))
            assertEquals(from.dao().profiles(),to.dao().profiles())
        }finally{encrypted.fill(0)}
    }finally{pass.fill('\u0000');from.close();to.close()}
    Unit
 }
 @Test fun roundTripAndRejectConflictAtomically()=runBlocking {
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val from=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
    val to=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
    val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString();val pass="senha longa de teste".toCharArray()
    try{
        from.dao().createProfile(ProfileRow(p,"Aprendiz","LEFT"));from.dao().createProfile(ProfileRow(q,"Outro","RIGHT"))
        from.dao().recordAttempt(PracticeRow(UUID.randomUUID().toString(),p,"lab.line.up",true,true,1));from.dao().addFavorite(FavoriteRow(p,"lumos"));from.dao().recordSchoolCredit(SchoolCreditRow(p,"year1-light",1,1));from.dao().recordDuel(DuelResultRow(UUID.randomUUID().toString(),p,q,"FIRST_WINS",1))
        from.dao().saveAdventure(AdventureProgressRow(p,"library",1,"shelf",true))
        from.dao().saveAdventure(AdventureProgressRow(p,"garden-bridge",1,"garden",false))
        from.dao().saveMiniGame(MiniGameProgressRow(p,"MEMORY",3,false))
        from.dao().saveMiniGame(MiniGameProgressRow(p,"SPELL_QUIZ",3,false))
        from.dao().saveMiniGame(MiniGameProgressRow(p,"MASTER_QUIZ",1,true))
        val file=LocalBackup.export(from,pass)
        try{LocalBackup.restore(to,file,"senha inválida longa".toCharArray());fail("Senha incorreta aceita")}catch(_:Exception){}
        assertTrue(to.dao().profiles().isEmpty())
        to.dao().createProfile(ProfileRow(q,"Já existente","LEFT"))
        try{LocalBackup.restore(to,file,pass);fail("Conflito aceito")}catch(_:IllegalArgumentException){}
        assertEquals(listOf(q),to.dao().profiles().map{it.id})
        val clean=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        try{assertEquals(2,LocalBackup.restore(clean,file,pass));assertEquals(1,clean.dao().successes(p));assertEquals(listOf("lumos"),clean.dao().favorites(p));assertEquals("year1-light",clean.dao().schoolCredits(p).single().lessonId);assertEquals("FIRST_WINS",clean.dao().allDuels().single().outcome);assertEquals(AdventureProgressRow(p,"library",1,"shelf",true),clean.dao().adventure(p,"library"));assertTrue(clean.dao().adventure(q,"library")==null);assertEquals("garden",clean.dao().adventure(p,"garden-bridge")?.node);assertEquals(3,clean.dao().miniGames(p).size);assertTrue(clean.dao().miniGames(q).isEmpty());assertEquals(MiniGameProgressRow(p,"MASTER_QUIZ",1,true),clean.dao().miniGames(p).first{it.kind=="MASTER_QUIZ"})}
        finally{clean.close()}
    }finally{pass.fill('\u0000');from.close();to.close()}
    Unit
 }
}
