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

 @Test fun pinKeystorePersistsAndBlocksFiveWrongAttempts(){
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val ns="pin_test_"+UUID.randomUUID().toString()
    val alias="mundomagia.test.$ns"
    val prefs=ctx.getSharedPreferences(ns,Context.MODE_PRIVATE)
    try {
        val v=ParentPinVault(ctx,ns)
        assertFalse(v.verify("123456".toCharArray()))
        assertFalse(v.enroll("123456".toCharArray(),"123457".toCharArray()))
        assertTrue(v.enroll("123456".toCharArray(),"123456".toCharArray()))
        assertFalse(v.enroll("654321".toCharArray(),"654321".toCharArray()))
        val reopened=ParentPinVault(ctx,ns)
        assertTrue(reopened.enrolled())
        assertTrue(reopened.verify("123456".toCharArray()))
        assertTrue(KeyStore.getInstance("AndroidKeyStore").apply{load(null)}.containsAlias(alias))
        assertFalse(prefs.all.values.any{it=="123456"})
        repeat(5){assertFalse(reopened.verify("999999".toCharArray()))}
        assertEquals(5,prefs.getInt("failures",0))
        assertTrue(prefs.getLong("until",0)>System.currentTimeMillis())
        assertFalse(ParentPinVault(ctx,ns).verify("123456".toCharArray()))
        assertTrue(prefs.edit().putLong("until",1).putLong("last",1).commit())
        assertFalse("Advancing the wall clock must not bypass the lockout",ParentPinVault(ctx,ns).verify("123456".toCharArray()))
        assertTrue(prefs.edit().remove("elapsedLast").remove("elapsedUntil").remove("elapsedBoot").commit())
        assertFalse("A legacy lockout must be migrated conservatively",ParentPinVault(ctx,ns).verify("123456".toCharArray()))
        assertTrue(prefs.getLong("elapsedUntil",0)>android.os.SystemClock.elapsedRealtime())
    } finally {
        prefs.edit().clear().commit()
        ctx.deleteSharedPreferences(ns)
        KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
    }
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

 @Test fun concurrentVaultInstancesCannotOverwriteEnrollmentOrLoseAttempts(){
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val ns="pin_concurrent_"+UUID.randomUUID().toString()
    val alias="mundomagia.test.$ns"
    val prefs=ctx.getSharedPreferences(ns,Context.MODE_PRIVATE)
    val pool=java.util.concurrent.Executors.newFixedThreadPool(6)
    try {
        val start=java.util.concurrent.CountDownLatch(1)
        val first=pool.submit<Boolean>{start.await();ParentPinVault(ctx,ns).enroll("123456".toCharArray(),"123456".toCharArray())}
        val second=pool.submit<Boolean>{start.await();ParentPinVault(ctx,ns).enroll("654321".toCharArray(),"654321".toCharArray())}
        start.countDown()
        val a=first.get(60,java.util.concurrent.TimeUnit.SECONDS)
        val b=second.get(60,java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(a.xor(b))
        val winner=if(a)"123456" else "654321"
        assertTrue(ParentPinVault(ctx,ns).verify(winner.toCharArray()))
        val attemptsStart=java.util.concurrent.CountDownLatch(1)
        val attempts=(1..6).map{pool.submit<Boolean>{attemptsStart.await();ParentPinVault(ctx,ns).verify("999999".toCharArray())}}
        attemptsStart.countDown()
        attempts.forEach{assertFalse(it.get(60,java.util.concurrent.TimeUnit.SECONDS))}
        assertEquals(5,prefs.getInt("failures",0))
        assertTrue(prefs.getLong("until",0)>System.currentTimeMillis())
        assertFalse(ParentPinVault(ctx,ns).verify(winner.toCharArray()))
    }finally{
        pool.shutdownNow()
        prefs.edit().clear().commit()
        ctx.deleteSharedPreferences(ns)
        KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
    }
 }

 @Test fun rotationRequiresCurrentPinAndDurableRevocationAcrossVaultInstances(){
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val ns="pin_rotation_"+UUID.randomUUID()
    val alias="mundomagia.test.$ns"
    val prefs=ctx.getSharedPreferences(ns,Context.MODE_PRIVATE)
    val vault=ParentPinVault(ctx,ns)
    try{
        assertTrue(vault.enroll("123456".toCharArray(),"123456".toCharArray()))
        val salt=prefs.getString("salt",null)
        val verifier=prefs.getString("verifier",null)
        var revocations=0
        val old="999999".toCharArray();val next="654321".toCharArray();val confirmation="654321".toCharArray()
        assertFalse(vault.change(old,next,confirmation){revocations++;true})
        assertTrue(old.all{it=='\u0000'}&&next.all{it=='\u0000'}&&confirmation.all{it=='\u0000'})
        assertEquals(0,revocations)
        assertFalse(vault.change("123456".toCharArray(),"654321".toCharArray(),"654320".toCharArray()){revocations++;true})
        assertEquals(0,revocations)
        assertFalse(vault.change("123456".toCharArray(),"654321".toCharArray(),"654321".toCharArray()){revocations++;false})
        assertEquals(1,revocations)
        assertEquals(salt,prefs.getString("salt",null));assertEquals(verifier,prefs.getString("verifier",null))
        assertTrue(ParentPinVault(ctx,ns).verify("123456".toCharArray()))
        assertTrue(vault.change("123456".toCharArray(),"654321".toCharArray(),"654321".toCharArray()){revocations++;true})
        assertEquals(2,revocations)
        assertNotEquals(salt,prefs.getString("salt",null));assertNotEquals(verifier,prefs.getString("verifier",null))
        assertFalse(ParentPinVault(ctx,ns).verify("123456".toCharArray()))
        assertTrue(ParentPinVault(ctx,ns).verify("654321".toCharArray()))
        assertFalse(prefs.all.values.any{it=="123456"||it=="654321"})
        repeat(5){assertFalse(ParentPinVault(ctx,ns).verify("999999".toCharArray()))}
        assertFalse(vault.change("654321".toCharArray(),"123456".toCharArray(),"123456".toCharArray()){revocations++;true})
        assertEquals(2,revocations)
    }finally{
        ctx.deleteSharedPreferences(ns)
        KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
    }
 }

 @Test fun protectedAudioCeilingPersistsAndInvalidValuesFailSilent(){
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val ns="audio_limit_"+UUID.randomUUID()
    val alias="mundomagia.test.$ns"
    val prefs=ctx.getSharedPreferences(ns,Context.MODE_PRIVATE)
    val vault=ParentPinVault(ctx,ns)
    try{
        assertEquals(35,vault.audioCeiling())
        assertFalse(vault.setAudioCeiling("123456".toCharArray(),10))
        assertTrue(vault.enroll("123456".toCharArray(),"123456".toCharArray()))
        val wrong="999999".toCharArray()
        assertFalse(vault.setAudioCeiling(wrong,10))
        assertTrue(wrong.all{it=='\u0000'})
        assertFalse(vault.setAudioCeiling("123456".toCharArray(),36))
        assertEquals(35,vault.audioCeiling())
        assertTrue(vault.setAudioCeiling("123456".toCharArray(),10))
        val reopened=ParentPinVault(ctx,ns)
        assertEquals(10,reopened.audioCeiling())
        assertTrue(reopened.setAudioCeiling("123456".toCharArray(),0))
        assertEquals(0,vault.audioCeiling())
        assertTrue(prefs.edit().putInt("audio_ceiling_percent",100).commit())
        assertEquals(0,reopened.audioCeiling())
        assertTrue(prefs.edit().putString("audio_ceiling_percent","invalid").commit())
        assertEquals(0,vault.audioCeiling())
        assertTrue(reopened.setAudioCeiling("123456".toCharArray(),20))
        assertEquals(20,vault.audioCeiling())
    }finally{
        ctx.deleteSharedPreferences(ns)
        KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
    }
 }
}
