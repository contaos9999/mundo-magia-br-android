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
    @Test fun m37LegacyUpgradeConsumesCurrentContextAndPreservesRealDataOnRejection()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val file=File(ctx.cacheDir,"upgrade-"+UUID.randomUUID()+".preferences_pb")
        val job=SupervisorJob()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val id=UUID.randomUUID().toString()
        val a=ProtectedSessionAuthority{1000L}
        val adventure=ctx.getSharedPreferences("adventures_"+id,Context.MODE_PRIVATE)
        try{
            val legacy=ProfilePracticeStore(PreferenceDataStoreFactory.create(scope=CoroutineScope(Dispatchers.IO+job),produceFile={file}))
            val expected=ProfilePracticePreferences(PracticeModality.VOICE,Sensitivity.VERY_STRICT)
            db.dao().createProfile(ProfileRow(id,"Aprendiz","LEFT"))
            legacy.save(id,expected)
            val raw=JSONObject().put("story","library").put("version",1).put("node","shelf").put("paused",true).toString()
            assertTrue(adventure.edit().putString("library",raw).commit())
            a.bindProfile(id)
            val live=a.securityContext()
            for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
                assertFalse(LocalUpgrade.migrateAuthorized(ctx,db,legacy,a,bad))
                assertNull(db.dao().adventure(id,"library"))
                assertNull(db.dao().practicePreferences(id))
            }
            a.revokeAll()
            assertFalse(LocalUpgrade.migrateAuthorized(ctx,db,legacy,a,live))
            assertTrue(LocalUpgrade.migrateProfileAuthorized(ctx,db,legacy,id,a,a.securityContext()))
            assertEquals("shelf",db.dao().adventure(id,"library")?.node)
            assertEquals(expected,ProfilePracticeRepository.checked(checkNotNull(db.dao().practicePreferences(id))))
            legacy.save(id,ProfilePracticePreferences())
            assertTrue(LocalUpgrade.migrateAuthorized(ctx,db,legacy,a,a.securityContext()))
            assertEquals(expected,ProfilePracticeRepository.checked(checkNotNull(db.dao().practicePreferences(id))))
            assertEquals(raw,adventure.getString("library",null))
        }finally{a.revokeAll();db.close();job.cancelAndJoin();file.delete();ctx.deleteSharedPreferences("adventures_"+id)}
        Unit
    }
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
            val first=ProfilePracticePreferences(PracticeModality.VOICE,Sensitivity.VERY_STRICT,sound=false)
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
