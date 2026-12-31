package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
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
 @Test fun yearsOfPracticeStillFitInTheCopyAndEveryStarIsCounted()=runBlocking{
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val from=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
    val to=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
    val p=UUID.randomUUID().toString();val pass="senha longa de teste".toCharArray()
    try{
        from.dao().createProfile(ProfileRow(p,"Aprendiz","LEFT"))
        from.withTransaction{
            // The successes are the oldest rows: the recent list no longer reaches them.
            repeat(40){from.dao().recordAttempt(PracticeRow(UUID.randomUUID().toString(),p,"lab.line.up",true,true,1L+it))}
            repeat(12_000){from.dao().recordAttempt(PracticeRow(UUID.randomUUID().toString(),p,"lab.line.down",false,true,1_000L+it))}
        }
        assertTrue(from.dao().recentPractice(p).none{it.accepted})
        assertEquals(listOf(MovementTotal("lab.line.up",40)),from.dao().successesByMovement(p))
        val file=LocalBackup.export(from,pass)
        assertEquals(1,LocalBackup.restore(to,file,pass))
        assertEquals("Nenhuma estrela fica fora da cópia",40,to.dao().successes(p))
        assertTrue(to.dao().allAttempts().size in 1_000..10_000)
        // The phone that already holds more than one copy can hold still accepts its own copy.
        LocalBackup.restore(from,file,pass,recoverMissing=true)
        assertEquals(12_040,from.dao().allAttempts().size)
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

 @Test fun authenticatedMalformedRowsAndLateCollisionNeverMutateDestination()=runBlocking{
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val from=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
    val to=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
    val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
    val id=UUID.randomUUID().toString();val pass="senha longa de teste".toCharArray()
    try{
        val source=ProfileRow(p,"Aprendiz","LEFT");val existing=ProfileRow(q,"Existente","RIGHT")
        val attempt=PracticeRow(id,p,"lab.line.up",true,true,1)
        val collision=attempt.copy(profileId=q)
        from.dao().createProfile(source);from.dao().recordAttempt(attempt)
        from.dao().addFavorite(FavoriteRow(p,"lumos"))
        from.dao().importPracticePreferences(ProfilePracticeRepository.row(p,br.com.mundomagia.domain.ProfilePracticePreferences()))
        to.dao().createProfile(existing);to.dao().recordAttempt(collision)
        to.dao().addFavorite(FavoriteRow(q,"nox"))
        val archive=LocalBackup.export(from,pass)
        val plain=br.com.mundomagia.domain.BackupCipher.decrypt(archive,pass)
        try{
            suspend fun unchanged(){
                assertEquals(listOf(existing),to.dao().profiles())
                assertEquals(listOf(collision),to.dao().allAttempts())
                assertEquals(listOf(FavoriteRow(q,"nox")),to.dao().allFavorites())
                assertTrue(to.dao().allPracticePreferences().isEmpty())
            }
            val mutations:List<(org.json.JSONObject)->Unit> = listOf(
                {it.put("schema","7");Unit},
                {it.getJSONArray("profiles").getJSONObject(0).put("nickname",42);Unit},
                {it.getJSONArray("profiles").getJSONObject(0).put("token","unexpected");Unit},
                {it.getJSONArray("attempts").getJSONObject(0).put("accepted","true");Unit},
                {it.getJSONArray("attempts").getJSONObject(0).put("createdAt",1.5);Unit},
                {it.getJSONArray("favorites").getJSONObject(0).put("spellId",org.json.JSONObject.NULL);Unit},
                {it.getJSONArray("practicePreferences").getJSONObject(0).put("version","2");Unit},
                {it.getJSONArray("practicePreferences").getJSONObject(0).put("sound","false");Unit}
            )
            // Reject malformed authenticated payloads in an empty database too, so
            // a later primary-key collision cannot mask schema-validation defects.
            val empty=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
            try{
                for(mutate in mutations){
                    val json=org.json.JSONObject(plain.toString(Charsets.UTF_8));mutate(json)
                    val payload=json.toString().toByteArray(Charsets.UTF_8)
                    val file=try{br.com.mundomagia.domain.BackupCipher.encrypt(payload,pass)}finally{payload.fill(0)}
                    try{
                        assertTrue(runCatching{LocalBackup.restore(empty,file,pass)}.isFailure)
                        assertTrue(empty.dao().profiles().isEmpty())
                        assertTrue(empty.dao().allAttempts().isEmpty())
                        assertTrue(empty.dao().allFavorites().isEmpty())
                        assertTrue(empty.dao().allPracticePreferences().isEmpty())
                    }finally{file.fill(0)}
                }
                assertEquals(1,LocalBackup.restore(empty,archive,pass))
                assertEquals(listOf(attempt),empty.dao().allAttempts())
            }finally{empty.close()}
            // Valid data reaches the transaction, creates the new profile, then
            // collides with a pre-existing attempt ID. All writes must roll back.
            assertTrue(runCatching{LocalBackup.restore(to,archive,pass)}.isFailure)
            unchanged()
        }finally{plain.fill(0);archive.fill(0)}
    }finally{pass.fill('\u0000');from.close();to.close()}
    Unit
 }
}
