package br.com.mundomagia.app
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class SceneBindingStorageTest {
    @Test fun versionedBindingRoundTripAndLegacy(){
        val scene=ResidentialScene("Luz",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"America/Bahia"),"lumos")
        assertEquals(scene,ResidentialSceneStorage.decode(ResidentialSceneStorage.encode(scene)))
        val j=JSONObject(ResidentialSceneStorage.encode(scene));j.remove("spell");j.put("version",1)
        assertEquals(scene.copy(spellId=null),ResidentialSceneStorage.decode(j.toString()))
        j.put("version",2);j.put("spell","nox")
        assertTrue(runCatching{ResidentialSceneStorage.decode(j.toString())}.isFailure)
    }
    @Test fun duplicateSpellBindingsRejectedByPersistedSceneConsumer(){
        val ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(ctx)
        val prefs=ctx.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val before=prefs.getStringSet("definitions",null)?.toSet()
        val scene=ResidentialScene("Luz A",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"UTC"),"lumos")
        val duplicate=scene.copy(name="Luz B",steps=listOf(ResidentialStep("light.b",true)))
        val valid=setOf(ResidentialSceneStorage.encode(scene))
        val invalid=valid+ResidentialSceneStorage.encode(duplicate)
        val token="synthetic-scene-contract".toCharArray()
        try{
            vault.revoke()
            assertTrue(prefs.edit().putStringSet("definitions",valid).commit())
            assertTrue(runCatching{vault.replaceSceneDefinitions(listOf(scene),listOf(scene,duplicate))}.isFailure)
            assertEquals(valid,prefs.getStringSet("definitions",null))
            assertTrue(prefs.edit().putStringSet("definitions",invalid).commit())
            val plan=LightingSchedule(scene,600,setOf(1),System.currentTimeMillis(),android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
            assertFalse(vault.install(plan,token,"",vault.generation()){true})
            assertFalse(vault.configured())
            assertEquals(invalid,prefs.getStringSet("definitions",null))
        }finally{
            token.fill('\u0000');vault.revoke()
            val edit=prefs.edit()
            if(before==null)edit.remove("definitions")else edit.putStringSet("definitions",before)
            edit.commit()
        }
    }
    @Test fun sceneV3IdentityRevisionAndOwnershipRoundTrip(){
        val owner=java.util.UUID.randomUUID().toString()
        val id=java.util.UUID.randomUUID().toString()
        val legacy=ResidentialScene("Luz",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"UTC"))
        val scene=legacy.copy(definitionId=id,revision=1,ownerProfileId=owner)
        val raw=ResidentialSceneStorage.encode(scene)
        assertEquals(scene,ResidentialSceneStorage.decode(raw))
        assertEquals(legacy,ResidentialSceneStorage.decode(ResidentialSceneStorage.encode(legacy)))
        assertFalse(legacy.ownedBy(owner))
        for(bad in listOf(JSONObject(raw).put("revision",0),JSONObject(raw).put("revision","1"),
            JSONObject(raw).put("version",4),JSONObject(raw).put("id","not-uuid"),JSONObject(raw).put("owner",1))){
            assertTrue(runCatching{ResidentialSceneStorage.decode(bad.toString())}.isFailure)
        }
    }
    @Test fun persistedRevisionRejectsForeignEditAndRevokesOldSchedule(){
        val ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(ctx)
        val prefs=ctx.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val before=prefs.getStringSet("definitions",null)?.toSet()
        val owner=java.util.UUID.randomUUID().toString()
        val foreign=java.util.UUID.randomUUID().toString()
        val scene=ResidentialScene("Luz versionada",SceneProvider.HA,"https://192.168.1.8",
            listOf(ResidentialStep("light.versioned",true)),SceneWindow(0,1439,"UTC"),
            definitionId=java.util.UUID.randomUUID().toString(),revision=1,ownerProfileId=owner)
        val updated=scene.copy(name="Luz revisada",revision=2)
        val other=scene.copy(name="Outra luz",definitionId=java.util.UUID.randomUUID().toString(),ownerProfileId=foreign)
        val old=listOf(scene,other)
        val next=listOf(updated,other)
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        val token="synthetic-versioned-schedule".toCharArray()
        try{
            vault.revoke()
            assertTrue(prefs.edit().putStringSet("definitions",old.map(ResidentialSceneStorage::encode).toSet()).commit())
            authority.bindProfile(owner)
            val now=System.currentTimeMillis()
            val tomorrow=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).plusDays(1)
            val plan=LightingSchedule(scene,720,setOf(tomorrow.dayOfWeek.value),now,android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
            val g=checkNotNull(authority.issue(authority.generation(),ProtectedScope.SCHEDULE_INSTALL,scheduleInstallTarget(plan,""),true,true))
            assertTrue(vault.installAuthorized(plan,token,"",vault.generation(),authority,g,authority.securityContext()){true})
            authority.revoke(g)
            val records=ctx.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE)
            val id=checkNotNull(records.getString("id",null))
            val bad=listOf(updated)
            val denied=checkNotNull(authority.issue(authority.generation(),ProtectedScope.SCENE_EDIT,sceneEditTarget(old,bad),true,true))
            assertFalse(vault.replaceSceneDefinitionsAuthorized(old,bad,authority,denied,authority.securityContext()))
            authority.revoke(denied)
            assertTrue(vault.active(id))
            val edit=checkNotNull(authority.issue(authority.generation(),ProtectedScope.SCENE_EDIT,sceneEditTarget(old,next),true,true))
            assertTrue(vault.replaceSceneDefinitionsAuthorized(old,next,authority,edit,authority.securityContext()))
            assertEquals(next.toSet(),prefs.getStringSet("definitions",emptySet())!!.map(ResidentialSceneStorage::decode).toSet())
            assertFalse(vault.active(id))
            assertNull(vault.claim(id,plan))
        }finally{
            token.fill('\u0000');authority.revokeAll();vault.revoke()
            val edit=prefs.edit()
            if(before==null)edit.remove("definitions")else edit.putStringSet("definitions",before)
            edit.commit()
        }
    }
    @Test fun revokedGenerationCannotBeReinstalled(){
        val ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(ctx)
        try{
            vault.revoke()
            val g=vault.generation()
            vault.revoke()
            val scene=ResidentialScene("Luz",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"America/Bahia"))
            val plan=LightingSchedule(scene,600,setOf(1),System.currentTimeMillis(),android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
            val token="token-test".toCharArray()
            try{assertFalse(vault.install(plan,token,"",g){true})}finally{token.fill('\u0000')}
            assertFalse(vault.configured())
        }finally{vault.revoke()}
    }
    @Test fun realScheduleConsumerAcceptsLegacyAndRejectsMissingCorruptOrChangedScene(){
        val ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(ctx)
        val prefs=ctx.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val before=prefs.getStringSet("definitions",null)?.toSet()
        val scene=ResidentialScene("Luz contrato",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"UTC"))
        val current=ResidentialSceneStorage.encode(scene)
        val legacy=JSONObject(current).apply{remove("spell");put("version",1)}.toString()
        val future=JSONObject(current).put("version",3).toString()
        val now=System.currentTimeMillis()
        val day=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).plusDays(1).dayOfWeek.value
        val plan=LightingSchedule(scene,600,setOf(day),now,android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
        val token="synthetic-contract-token".toCharArray()
        try{
            vault.revoke()
            for(raw in listOf(emptySet<String>(),setOf(future),setOf(current,legacy),setOf("{broken"))){
                assertTrue(prefs.edit().putStringSet("definitions",raw).commit())
                assertFalse(vault.install(plan,token,"",vault.generation()){true})
                assertFalse(vault.configured())
            }
            assertTrue(prefs.edit().putStringSet("definitions",setOf(legacy)).commit())
            assertTrue(vault.install(plan,token,"",vault.generation()){true})
            val records=ctx.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE)
            val id=checkNotNull(records.getString("id",null))
            val reopened=checkNotNull(LightingScheduleVault(ctx).read(id))
            try{assertEquals(plan,reopened.plan)}finally{reopened.secret.fill('\u0000')}
            assertNull(vault.claim(id,plan.copy(minute=601)))
            assertTrue(vault.active(id))
            // Simulate out-of-band corruption of the producer, not the normal UI edit path.
            assertTrue(prefs.edit().putStringSet("definitions",setOf(future)).commit())
            assertNull(vault.read(id))
            assertFalse(vault.active(id))
            assertNull(vault.claim(id,plan))
            assertTrue(prefs.edit().putStringSet("definitions",setOf(current)).commit())
            assertTrue(vault.install(plan,token,"",vault.generation()){true})
            val id2=checkNotNull(records.getString("id",null))
            assertTrue(vault.replaceSceneDefinitions(listOf(scene),listOf(scene.copy(name="Alterada"))))
            assertFalse(vault.active(id2))
            assertNull(vault.claim(id2,plan))
        }finally{
            token.fill('\u0000')
            vault.revoke()
            val edit=prefs.edit()
            if(before==null)edit.remove("definitions")else edit.putStringSet("definitions",before)
            edit.commit()
        }
    }
}
