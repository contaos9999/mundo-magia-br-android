package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.datastore.preferences.core.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ProfilePracticeBackupTest{
    @Test fun legacyPreferencesMigrateOnceAndBackupRestoresAtomically()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val file=File(ctx.cacheDir,"legacy-"+UUID.randomUUID()+".preferences_pb")
        val job=SupervisorJob()
        val src=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val dst=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        val pass="senha teste de preferências".toCharArray()
        try{
            val legacy=ProfilePracticeStore(PreferenceDataStoreFactory.create(scope=CoroutineScope(Dispatchers.IO+job),produceFile={file}))
            val first=ProfilePracticePreferences(PracticeModality.VOICE,Sensitivity.VERY_STRICT)
            val second=ProfilePracticePreferences(PracticeModality.TOUCH,Sensitivity.STRICT)
            src.dao().createProfile(ProfileRow(p,"Primeiro","LEFT"))
            src.dao().createProfile(ProfileRow(q,"Segundo","RIGHT"))
            legacy.save(p,first);legacy.save(q,second)
            val repo=ProfilePracticeRepository(src,legacy)
            repo.migrateAll()
            assertEquals(first,repo.read(p));assertEquals(second,repo.read(q))
            legacy.save(p,ProfilePracticePreferences())
            assertEquals(first,repo.read(p))
            val archive=LocalBackup.export(src,pass)
            val plain=BackupCipher.decrypt(archive,pass)
            try{
                val invalid=JSONObject(plain.toString(Charsets.UTF_8))
                invalid.getJSONArray("practicePreferences").getJSONObject(0).put("version",99)
                assertTrue(runCatching{LocalBackup.restore(dst,BackupCipher.encrypt(invalid.toString().toByteArray(),pass),pass)}.isFailure)
                assertTrue(dst.dao().profiles().isEmpty());assertTrue(dst.dao().allPracticePreferences().isEmpty())
            }finally{plain.fill(0)}
            assertEquals(2,LocalBackup.restore(dst,archive,pass))
            val restored=ProfilePracticeRepository(dst,legacy)
            assertEquals(first,restored.read(p));assertEquals(second,restored.read(q))
            assertTrue(runCatching{LocalBackup.restore(dst,archive,pass)}.isFailure)
            assertEquals(first,restored.read(p));assertEquals(second,restored.read(q))
        }finally{pass.fill('\u0000');src.close();dst.close();job.cancelAndJoin();file.delete()}
        Unit
    }
}
