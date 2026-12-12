package br.com.mundomagia.app
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.datastore.preferences.core.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ProfilePracticePreferencesTest{
    @Test fun isolatedProfileModesPersistAndNeverWeakenGlobalThreshold()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val file=File(ctx.cacheDir,"practice-"+UUID.randomUUID()+".preferences_pb")
        val a=UUID.randomUUID().toString();val b=UUID.randomUUID().toString()
        val job1=SupervisorJob();val job2=SupervisorJob()
        try{
            val ds=PreferenceDataStoreFactory.create(scope=CoroutineScope(Dispatchers.IO+job1),produceFile={file})
            val store=ProfilePracticeStore(ds)
            val global=LocalPreferences(false,Sensitivity.STRICT,true)
            LocalPreferencesStore(ds).save(global)
            assertEquals(ProfilePracticePreferences(),store.read(a))
            val first=ProfilePracticePreferences(PracticeModality.VOICE,Sensitivity.VERY_STRICT,sound=false)
            val second=ProfilePracticePreferences(PracticeModality.TOUCH,Sensitivity.STANDARD)
            store.save(a,first);store.save(b,second)
            assertEquals(global,LocalPreferencesStore(ds).read())
            job1.cancelAndJoin()
            val reopened=PreferenceDataStoreFactory.create(scope=CoroutineScope(Dispatchers.IO+job2),produceFile={file})
            val profiles=ProfilePracticeStore(reopened)
            assertEquals(first,profiles.read(a));assertEquals(second,profiles.read(b))
            assertEquals(.95,profiles.read(a).threshold(global,AdaptiveThreshold.baseline),.0001)
            assertEquals(.90,profiles.read(b).threshold(global,AdaptiveThreshold.baseline),.0001)
            assertTrue(runCatching{profiles.read("invalid")}.isFailure)
            reopened.edit{it[intPreferencesKey("practice_"+a+"_schema")]=99}
            assertTrue(runCatching{profiles.read(a)}.isFailure)
            assertTrue(runCatching{profiles.save(a,second)}.isFailure)
            assertEquals(second,profiles.read(b));assertEquals(global,LocalPreferencesStore(reopened).read())
            assertFalse(ProfileAudioPolicy.allows(true,a,a,first))
            assertTrue(ProfileAudioPolicy.allows(true,b,b,second))
            assertFalse(ProfileAudioPolicy.allows(false,b,b,second))
            assertFalse(ProfileAudioPolicy.allows(true,b,a,second))
            assertFalse(ProfileAudioPolicy.allows(true,b,b,null))
        }finally{job1.cancelAndJoin();job2.cancelAndJoin();file.delete()}
        Unit
    }
}
