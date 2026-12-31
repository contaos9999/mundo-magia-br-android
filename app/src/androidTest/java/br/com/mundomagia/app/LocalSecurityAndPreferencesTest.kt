package br.com.mundomagia.app

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import br.com.mundomagia.domain.LocalPreferences
import br.com.mundomagia.domain.Sensitivity
import br.com.mundomagia.domain.ProtectedSessionAuthority
import br.com.mundomagia.domain.PreferencesSchema
import br.com.mundomagia.domain.ProtectedScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import java.util.UUID
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class LocalSecurityAndPreferencesTest {
 @Test fun automaticBackupAndDeviceTransferExcludeAllAppStorage(){
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    assertEquals(0,ctx.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    val domains=setOf("root","file","database","sharedpref","external",
        "device_root","device_file","device_database","device_sharedpref")
    val excluded=mutableMapOf("cloud-backup" to mutableSetOf<String>(),"device-transfer" to mutableSetOf())
    var section:String?=null
    ctx.resources.getXml(R.xml.data_extraction_rules).use{parser->
        while(true){
            when(parser.next()){
                XmlPullParser.END_DOCUMENT->break
                XmlPullParser.START_TAG->when(parser.name){
                    "cloud-backup","device-transfer"->section=parser.name
                    "include"->fail("Automatic backup must not include app data")
                    "exclude"->{
                        val scope=checkNotNull(excluded[checkNotNull(section)])
                        assertEquals(".",parser.getAttributeValue(null,"path"))
                        assertTrue(scope.add(checkNotNull(parser.getAttributeValue(null,"domain"))))
                    }
                }
                XmlPullParser.END_TAG->if(parser.name==section)section=null
            }
        }
    }
    assertEquals(domains,excluded["cloud-backup"])
    assertEquals(domains,excluded["device-transfer"])
 }

 @Test fun m32ConsumesVersionedAppSettingsFromRealDataStoreWithoutPhysicalPermission()=runBlocking{
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val file=File(ctx.cacheDir,"policy-prefs-"+UUID.randomUUID()+".preferences_pb")
    val job=SupervisorJob()
    val authority=ProtectedSessionAuthority{1000L}
    try{
        val backing=PreferenceDataStoreFactory.create(scope=CoroutineScope(Dispatchers.IO+job),produceFile={file})
        val store=LocalPreferencesStore(backing)
        store.save(LocalPreferences(true,Sensitivity.STRICT,false))
        val actual=store.read()
        val valid=authority.settingsPolicy(PreferencesSchema.VERSION,actual)
        assertTrue(valid.audio);assertTrue(valid.motion);assertEquals(.90,valid.minimumConfidence,0.0)
        for(version in listOf(null,-1,0,2,99)){
            val denied=authority.settingsPolicy(version,actual)
            assertFalse(denied.audio);assertFalse(denied.motion);assertEquals(1.0,denied.minimumConfidence,0.0)
        }
        val absent=authority.settingsPolicy(PreferencesSchema.VERSION,null)
        assertFalse(absent.audio);assertFalse(absent.motion)
        store.save(LocalPreferences(false,Sensitivity.VERY_STRICT,true))
        val restricted=authority.settingsPolicy(PreferencesSchema.VERSION,store.read())
        assertFalse(restricted.audio);assertFalse(restricted.motion);assertEquals(.95,restricted.minimumConfidence,0.0)
        backing.edit{it[intPreferencesKey("schema_version")]=0}
        val migrated=authority.settingsPolicy(PreferencesSchema.VERSION,store.read())
        assertEquals(restricted,migrated)
        backing.edit{it[intPreferencesKey("schema_version")]=99}
        assertTrue(runCatching{store.read()}.isFailure)
        assertFalse(authority.settingsPolicy(null,null).audio)
        assertFalse(authority.dispatch(null,ProtectedScope.TV_POWER,"fixture"){fail("Settings must not authorize transport");true})
    }finally{job.cancelAndJoin();file.delete()}
    Unit
 }
 @Test fun m27ConsumesCurrentEditorSettingsFromRealDataStore()=runBlocking{
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val file=File(ctx.cacheDir,"scene-editor-"+UUID.randomUUID()+".preferences_pb")
    val job=SupervisorJob()
    try{
        val backing=PreferenceDataStoreFactory.create(scope=CoroutineScope(Dispatchers.IO+job),produceFile={file})
        val producer=LocalPreferencesStore(backing)
        val expected=LocalPreferences(false,Sensitivity.STRICT,true)
        producer.save(expected)
        val valid=producer.readSceneEditorSettings()
        assertEquals(expected,valid.settings)
        assertTrue(ResidentialSceneEditorPolicy.settingsCompatible(valid))
        assertFalse(ResidentialSceneEditorPolicy.settingsCompatible(null))
        for(version in listOf(-1,0,2,99))
            assertFalse(ResidentialSceneEditorPolicy.settingsCompatible(valid.copy(schemaVersion=version)))
        backing.edit{it[intPreferencesKey("schema_version")]=0}
        assertTrue(ResidentialSceneEditorPolicy.settingsCompatible(producer.readSceneEditorSettings()))
        backing.edit{it[intPreferencesKey("schema_version")]=99}
        assertTrue(runCatching{producer.readSceneEditorSettings()}.isFailure)
        assertFalse(ResidentialSceneEditorPolicy.settingsCompatible(runCatching{producer.readSceneEditorSettings()}.getOrNull()))
        assertEquals(99,backing.data.first()[intPreferencesKey("schema_version")])
    }finally{job.cancelAndJoin();file.delete()}
    Unit
 }
 @Test fun dataStorePersistsAndRejectsFutureSchema()=runBlocking {
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val file=File(ctx.cacheDir,"prefs-"+UUID.randomUUID()+".preferences_pb")
    val job1=SupervisorJob()
    val job2=SupervisorJob()
    try {
        val first=PreferenceDataStoreFactory.create(scope=CoroutineScope(Dispatchers.IO+job1),produceFile={file})
        val expected=LocalPreferences(false,Sensitivity.STRICT,true)
        LocalPreferencesStore(first).save(expected)
        job1.cancelAndJoin()
        val second=PreferenceDataStoreFactory.create(scope=CoroutineScope(Dispatchers.IO+job2),produceFile={file})
        val reopened=LocalPreferencesStore(second)
        assertEquals(expected,reopened.read())
        second.edit{it[intPreferencesKey("schema_version")]=99}
        try { reopened.save(LocalPreferences());fail("Deveria rejeitar esquema futuro") } catch(_:IllegalArgumentException){}
        try { reopened.read();fail("Deveria rejeitar leitura incompatível") } catch(_:IllegalArgumentException){}
    }finally{job1.cancelAndJoin();job2.cancelAndJoin();file.delete()}
    Unit
 }

 @Test fun volumeLimitSurvivesTheUpdateAndTheFormerPasswordIsErased(){
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val ns="audio_limit_"+UUID.randomUUID()
    val alias="mundomagia.test.$ns"
    val prefs=ctx.getSharedPreferences(ns,Context.MODE_PRIVATE)
    val ok=DeviceOwnerAnswer.CONFIRMED
    try{
        // As an older version left it: the verifier, the counters, the key and the limit.
        assertTrue(prefs.edit().putString("salt","s").putString("verifier","v").putInt("failures",5).putLong("until",9).putLong("elapsedUntil",9).putInt("audio_ceiling_percent",10).commit())
        javax.crypto.KeyGenerator.getInstance("HmacSHA256","AndroidKeyStore").apply{init(android.security.keystore.KeyGenParameterSpec.Builder(alias,android.security.keystore.KeyProperties.PURPOSE_SIGN).build())}.generateKey()
        val limit=AudioLimit(ctx,ns)
        limit.forgetFormerPin()
        assertEquals(setOf("audio_ceiling_percent"),prefs.all.keys)
        assertFalse(KeyStore.getInstance("AndroidKeyStore").apply{load(null)}.containsAlias(alias))
        assertEquals(10,limit.percent())
        limit.forgetFormerPin();assertEquals(10,AudioLimit(ctx,ns).percent())
        for(denied in listOf(DeviceOwnerAnswer.REFUSED,DeviceOwnerAnswer.NO_LOCK))assertFalse(limit.save(20,denied))
        assertFalse(limit.save(36,ok));assertEquals(10,limit.percent())
        assertTrue(limit.save(0,ok));assertEquals(0,AudioLimit(ctx,ns).percent())
        assertTrue(prefs.edit().putInt("audio_ceiling_percent",100).commit());assertEquals(0,limit.percent())
        assertTrue(prefs.edit().putString("audio_ceiling_percent","invalid").commit());assertEquals(0,limit.percent())
        assertTrue(limit.save(20,ok));assertEquals(20,limit.percent())
        assertTrue(prefs.edit().clear().commit());assertEquals(35,limit.percent())
    }finally{
        ctx.deleteSharedPreferences(ns)
        KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
    }
 }
}
