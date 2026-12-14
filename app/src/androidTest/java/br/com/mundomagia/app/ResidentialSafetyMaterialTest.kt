package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class ResidentialSafetyMaterialTest{
    private val scene=ResidentialScene("Luzes e TV",SceneProvider.HA,"https://192.168.1.8",
        listOf(ResidentialStep("light.a",true),ResidentialStep("media_player.tv",true),ResidentialStep("light.b",true)),
        SceneWindow(480,1320,"America/Bahia"))
    private val wall=Instant.parse("2026-11-30T15:00:00Z").toEpochMilli()
    private class FixturePort(private val fail:String?=null,private val onWrite:(ResidentialStep)->Unit={}):ResidentialPort{
        val writes=mutableListOf<String>()
        val state=mutableMapOf("light.a" to false,"media_player.tv" to false,"light.b" to false)
        override fun read(step:ResidentialStep)=state[step.resource]
        override fun write(step:ResidentialStep):Boolean{
            writes.add(step.resource)
            if(step.resource==fail)return false
            state[step.resource]=step.on;onWrite(step);return true
        }
    }
    @Test fun actualSceneEngineAndUiSummaryKeepSecondFailurePartialAndNeverReplay(){
        val decoded=ResidentialSceneStorage.decode(ResidentialSceneStorage.encode(scene))
        assertEquals(scene,decoded)
        val port=FixturePort("media_player.tv")
        val grant=ResidentialGrant(decoded,1000)
        val report=grant.execute(true,true,port,{1001},{wall},{true})
        assertEquals(listOf("light.a","media_player.tv"),port.writes)
        assertEquals(listOf(HomeResult.CONFIRMED,HomeResult.REQUESTED_UNCONFIRMED),report.steps.map{it.result.result})
        assertEquals(1,report.remaining)
        assertTrue(port.state["light.a"]==true);assertTrue(port.state["light.b"]==false)
        val summary=ResidentialSceneSummary.format(report,3)
        assertTrue(summary.startsWith("Cena parcialmente confirmada (1/3)"))
        assertTrue(summary.contains("light.a: estado confirmado"))
        assertTrue(summary.contains("media_player.tv: pedido sem confirmação"))
        assertTrue(summary.contains("Não iniciadas: 1"))
        assertEquals(3,grant.execute(true,true,port,{1002},{wall},{true}).remaining)
        assertEquals(2,port.writes.size)
    }
    @Test fun sceneCannotShutdownTvWithoutExplicitConfirmationEvenAfterDisplayGrantEnds(){
        val a=ProtectedSessionAuthority{1000L}
        val screen=checkNotNull(a.issue(a.generation(),ProtectedScope.CAST_DISPLAY,"receiver",true,true))
        val shutdown=scene.copy(steps=listOf(ResidentialStep("light.a",true),ResidentialStep("media_player.tv",false)))
        assertTrue(shutdown.valid());assertTrue(shutdown.requiresTvShutdownConfirmation())
        assertFalse(scene.requiresTvShutdownConfirmation())
        val target=residentialExecutionTarget(shutdown,false,"")
        // A live display cannot coexist with a new residential grant.
        assertNull(a.issue(a.generation(),ProtectedScope.RESIDENTIAL_SCENE,target,true,true))
        assertTrue(a.allows(screen,ProtectedScope.CAST_DISPLAY,"receiver"))
        a.revoke(screen)
        val g=checkNotNull(a.issue(a.generation(),ProtectedScope.RESIDENTIAL_SCENE,target,true,true))
        val live=a.securityContext()
        val port=FixturePort().apply{state["media_player.tv"]=true}
        fun execute(confirmed:Boolean)=ResidentialGrant(shutdown,1000).executeAuthorized(true,true,port,
            {1001},{wall},a,g,false,"",live,confirmed){true}
        assertEquals(2,execute(false).remaining)
        assertTrue(port.writes.isEmpty())
        assertEquals(true,port.state["media_player.tv"])
        val report=execute(true)
        assertEquals(0,report.remaining)
        assertEquals(listOf(HomeResult.CONFIRMED,HomeResult.CONFIRMED),report.steps.map{it.result.result})
        assertEquals(listOf("light.a","media_player.tv"),port.writes)
        assertEquals(false,port.state["media_player.tv"])
        assertEquals(2,execute(true).remaining)
        a.revokeAll()
        assertEquals(2,execute(true).remaining)
        assertEquals(2,port.writes.size)
    }
    @Test fun revokedSceneBlocksPendingActionsAndDeniedPinOrWindowCannotDispatch(){
        var active=true
        val port=FixturePort(onWrite={active=false})
        val grant=ResidentialGrant(scene,1000)
        val result=grant.execute(true,true,port,{1001},{wall},{active})
        assertEquals(listOf("light.a"),port.writes)
        assertEquals(2,result.remaining)
        assertEquals(HomeResult.REQUESTED_UNCONFIRMED,result.steps.single().result.result)
        active=true
        assertEquals(3,grant.execute(true,true,port,{1002},{wall},{active}).remaining)
        assertEquals(3,ResidentialGrant(scene,1000).execute(false,true,port,{1002},{wall},{true}).remaining)
        assertEquals(3,ResidentialGrant(scene,1000).execute(true,true,port,{1002},{wall-12*3600000L},{true}).remaining)
        assertEquals(listOf("light.a"),port.writes)
    }
    @Test fun emergencyStopCoordinatesLiveSceneQueueAndRealPersistedScheduleEvenOnLocalFailure(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(context)
        val defs=context.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val original=defs.getStringSet("definitions",null)?.toSet()
        val prefs=context.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE)
        val a=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        val work=androidx.work.WorkManager.getInstance(context)
        val synthetic=scene.copy(steps=listOf(ResidentialStep("light.a",true)),window=SceneWindow(0,1439,"UTC"))
        val now=System.currentTimeMillis()
        val tomorrow=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).plusDays(1)
        val plan=LightingSchedule(synthetic,720,setOf(tomorrow.dayOfWeek.value),now,android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(context))
        val secret="emergency-synthetic-token".toCharArray()
        try{
            vault.revoke()
            assertTrue(defs.edit().putStringSet("definitions",setOf(ResidentialSceneStorage.encode(synthetic))).commit())
            val install=checkNotNull(a.issue(a.generation(),ProtectedScope.SCHEDULE_INSTALL,scheduleInstallTarget(plan,""),true,true))
            assertTrue(vault.installAuthorized(plan,secret,"",vault.generation(),a,install,a.securityContext()){true})
            val id=checkNotNull(prefs.getString("id",null))
            assertTrue(vault.configured())
            assertNull(vault.claim(id,plan)) // outside authorized time
            a.revoke(install)
            val scope=ProtectedScope.RESIDENTIAL_SCENE
            val target=residentialExecutionTarget(scene,false,"")
            val grant=checkNotNull(a.issue(a.generation(),scope,target,true,true))
            val live=a.securityContext()
            var stopped:EmergencyStopCoordinator.Result?=null
            val port=FixturePort(onWrite={
                stopped=EmergencyStopCoordinator.stop(a,vault){error("Synthetic close failure")}
            })
            val start=android.os.SystemClock.elapsedRealtime()
            val run=ResidentialGrant(scene,start)
            val report=run.executeAuthorized(true,true,port,android.os.SystemClock::elapsedRealtime,{wall},a,grant,false,"",live){true}
            assertEquals(EmergencyStopCoordinator.Result(false,true),stopped)
            assertEquals(listOf("light.a"),port.writes)
            assertEquals(2,report.remaining)
            assertEquals(HomeResult.REQUESTED_UNCONFIRMED,report.steps.single().result.result)
            assertFalse(a.allows(grant,scope,target))
            assertFalse(vault.configured());assertNull(vault.read(id))
            assertFalse(vault.occurrenceGate(id,123L){true}.dispatch{fail("Revoked schedule dispatched");true})
            assertEquals(3,ResidentialGrant(scene,start).executeAuthorized(true,true,port,android.os.SystemClock::elapsedRealtime,{wall},a,grant,false,"",live){true}.remaining)
            assertEquals(listOf("light.a"),port.writes)
        }finally{
            a.revokeAll();secret.fill('\u0000');vault.revoke()
            work.cancelUniqueWork("mmb-lighting-schedule").result.get(10,java.util.concurrent.TimeUnit.SECONDS)
            val edit=defs.edit()
            if(original==null)edit.remove("definitions")else edit.putStringSet("definitions",original)
            edit.commit()
        }
    }

    @Test fun m10SceneConsumerRejectsAbsentOldInvalidAndWrongContextBeforeAnyProviderCall(){
        val a=ProtectedSessionAuthority{1000L}
        a.bindProfile("a")
        val bound=residentialExecutionTarget(scene,false,"")
        val scope=ProtectedScope.RESIDENTIAL_SCENE
        val g=checkNotNull(a.issue(a.generation(),scope,bound,true,true))
        val ctx=a.securityContext()
        val calls=mutableListOf<String>()
        val port=object:ResidentialPort{
            val state=mutableMapOf<String,Boolean>()
            override fun read(step:ResidentialStep):Boolean{calls.add("read");return state[step.resource]?:false}
            override fun write(step:ResidentialStep):Boolean{calls.add("write");state[step.resource]=step.on;return true}
        }
        fun run(c:SecurityContext?)=ResidentialGrant(scene,1000).executeAuthorized(true,true,port,{1001},{wall},a,g,false,"",c){true}
        for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(schemaVersion=2),ctx.copy(generation=-1),ctx.copy(profileId="b"))){
            assertEquals(scene.steps.size,run(bad).remaining)
        }
        assertTrue(calls.isEmpty())
        assertEquals(0,run(ctx).remaining)
        assertEquals(3,calls.count{it=="write"})
        val before=calls.toList()
        a.bindProfile("b")
        assertEquals(scene.steps.size,run(ctx).remaining)
        assertEquals(before,calls)
    }

    @Test fun m10ScenePolicyRefusesWrongGrantAndRevokesPendingWrites(){
        val a=ProtectedSessionAuthority{1000L}
        val scope=ProtectedScope.RESIDENTIAL_SCENE
        val bound=residentialExecutionTarget(scene,false,"")
        val wrong=checkNotNull(a.issue(a.generation(),ProtectedScope.TV_POWER,bound,true,true))
        val port=FixturePort()
        fun run(g:ProtectedSessionAuthority.Grant?,cert:String,c:SecurityContext?,p:ResidentialPort=port)=
            ResidentialGrant(scene,1000).executeAuthorized(true,true,p,{1001},{wall},a,g,false,cert,c){true}
        val wrongContext=a.securityContext()
        assertEquals(3,run(wrong,"",wrongContext).remaining)
        assertEquals(3,run(null,"",wrongContext).remaining)
        assertTrue(port.writes.isEmpty())
        a.revoke(wrong)
        val grant=checkNotNull(a.issue(a.generation(),scope,bound,true,true))
        val live=a.securityContext()
        for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
            assertEquals(3,run(grant,"",bad).remaining)
        }
        assertEquals(3,run(grant,"other",live).remaining)
        assertTrue(port.writes.isEmpty())
        val revoked=FixturePort(onWrite={a.revoke(grant)})
        val result=run(grant,"",live,revoked)
        assertEquals(listOf("light.a"),revoked.writes)
        assertEquals(2,result.remaining)
        assertEquals(HomeResult.REQUESTED_UNCONFIRMED,result.steps.single().result.result)
        assertEquals(3,run(grant,"",live).remaining)
        assertTrue(port.writes.isEmpty())
    }

    @Test fun storedScheduleRespectsTimeZoneWindowAndSkipsAmbiguousOrMissingHours(){
        val start=Instant.parse("2026-11-30T14:00:00Z").toEpochMilli()
        val s=scene.copy(steps=listOf(ResidentialStep("light.a",true)))
        val bahia=LightingSchedule(s,720,setOf(1),start,1000,1)
        val saoPaulo=bahia.copy(scene=s.copy(window=SceneWindow(480,1320,"UTC")))
        val due=start+3600000L
        assertEquals(due,bahia.due(due,3601000,1,0))
        assertNull(saoPaulo.due(due,3601000,1,0))
        assertNull(bahia.due(due-1,3600999,1,0))
        assertNull(bahia.due(due+1200000,4801000,1,0))
        assertNull(bahia.due(due,1000,1,0))
        assertNull(bahia.due(due,3601000,2,0))
        // DST gap and overlap are rejected instead of choosing an implicit offset.
        for((created,at) in listOf("2026-03-08T05:00:00Z" to "2026-03-08T07:30:00Z","2026-11-01T04:00:00Z" to "2026-11-01T06:30:00Z")){
            val c=Instant.parse(created).toEpochMilli();val t=Instant.parse(at).toEpochMilli()
            val minute=if(created.contains("03-08"))150 else 90
            val plan=LightingSchedule(s.copy(window=SceneWindow(0,1439,"America/New_York")),minute,setOf(7),c,1000,1)
            assertNull(plan.due(t,1000+t-c,1,0))
        }
    }

    @Test fun deniedOrStaleScheduleRegistrationDoesNotChangeDurableAuthorization(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(context)
        val generation=vault.generation()
        val before=context.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE).all.toMap()
        val plan=LightingSchedule(scene.copy(steps=listOf(ResidentialStep("light.a",true))),720,setOf(1),wall,1000,1)
        val secret="synthetic-test-token".toCharArray()
        try{
            assertFalse(vault.install(plan,secret,"",generation){false})
            assertFalse(vault.install(plan,secret,"",generation-1){true})
            assertEquals(before,context.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE).all)
            assertEquals(generation,vault.generation())
        }finally{secret.fill('\u0000')}
    }

    @Test fun savedMixedSceneReopensAndExecutesBothConfirmedFixtureActions(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs=context.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val original=prefs.getStringSet("definitions",null)?.toSet()
        val vault=LightingScheduleVault(context)
        val profile=java.util.UUID.randomUUID().toString()
        val a=ProtectedSessionAuthority{1000L}
        a.bindProfile(profile)
        val draft=scene.copy(steps=listOf(ResidentialStep("light.a",true),ResidentialStep("media_player.tv",true)),
            definitionId=java.util.UUID.randomUUID().toString(),revision=1,ownerProfileId=profile)
        try{
            vault.revoke()
            assertTrue(prefs.edit().putStringSet("definitions",emptySet()).commit())
            val capabilities=checkNotNull(ResidentialSceneEditorPolicy.delivery(draft))
            assertTrue(ResidentialSceneEditorPolicy.admits(draft,capabilities))
            assertEquals(listOf(SceneEditorDeviceKind.LIGHT,SceneEditorDeviceKind.TV),capabilities.actions.map{it.kind})
            val editTarget=sceneEditTarget(emptyList(),listOf(draft))
            val edit=checkNotNull(a.issue(a.generation(),ProtectedScope.SCENE_EDIT,editTarget,true,true))
            assertTrue(vault.replaceSceneDefinitionsAuthorized(emptyList(),listOf(draft),a,edit,a.securityContext()))
            a.revoke(edit)
            val stored=ResidentialSceneStorage.decode(prefs.getStringSet("definitions",emptySet())!!.single())
            assertEquals(draft,stored)
            val port=FixturePort()
            val target=residentialExecutionTarget(stored,false,"")
            val grant=checkNotNull(a.issue(a.generation(),ProtectedScope.RESIDENTIAL_SCENE,target,true,true))
            val live=a.securityContext()
            val runner=ResidentialGrant(stored,1000)
            val result=runner.executeDelivered(ResidentialAdapterDelivery.forScene(stored,port),true,true,{1001},{wall},
                a,grant,false,"",live,active={true})
            assertEquals(0,result.remaining)
            assertEquals(listOf(HomeResult.CONFIRMED,HomeResult.CONFIRMED),result.steps.map{it.result.result})
            assertEquals(listOf("light.a","media_player.tv"),port.writes)
            assertEquals(true,port.state["light.a"]);assertEquals(true,port.state["media_player.tv"])
            assertEquals(2,runner.executeDelivered(ResidentialAdapterDelivery.forScene(stored,port),true,true,{1002},{wall},
                a,grant,false,"",live,active={true}).remaining)
            assertEquals(2,port.writes.size)
        }finally{
            a.revokeAll();vault.revoke()
            val restore=prefs.edit()
            if(original==null)restore.remove("definitions")else restore.putStringSet("definitions",original)
            restore.commit()
        }
    }

    @Test fun m27SceneEditorConsumesCentralPolicyBeforeChangingRealDefinitions(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(context)
        val prefs=context.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val original=prefs.getStringSet("definitions",null)?.toSet()
        val previous=listOf(scene)
        val updated=listOf(scene.copy(name="Cena atualizada",definitionId=java.util.UUID.randomUUID().toString(),revision=1))
        val a=ProtectedSessionAuthority{1000L}
        val bound=sceneEditTarget(previous,updated)
        try{
            assertTrue(prefs.edit().putStringSet("definitions",setOf(ResidentialSceneStorage.encode(scene))).commit())
            val g=checkNotNull(a.issue(a.generation(),ProtectedScope.SCENE_EDIT,bound,true,true))
            val live=a.securityContext()
            val before=prefs.all.toMap()
            for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
                assertFalse(vault.replaceSceneDefinitionsAuthorized(previous,updated,a,g,bad))
            }
            assertFalse(vault.replaceSceneDefinitionsAuthorized(previous,updated,a,null,live))
            assertFalse(vault.replaceSceneDefinitionsAuthorized(previous,listOf(scene.copy(name="Outro")),a,g,live))
            assertEquals(before,prefs.all)
            assertTrue(vault.replaceSceneDefinitionsAuthorized(previous,updated,a,g,live))
            assertEquals(setOf(ResidentialSceneStorage.encode(updated.single())),prefs.getStringSet("definitions",null))
            a.revoke(g)
            assertFalse(vault.replaceSceneDefinitionsAuthorized(updated,previous,a,g,live))
            assertEquals(setOf(ResidentialSceneStorage.encode(updated.single())),prefs.getStringSet("definitions",null))
        }finally{
            a.revokeAll();vault.revoke()
            val edit=prefs.edit()
            if(original==null)edit.remove("definitions")else edit.putStringSet("definitions",original)
            edit.commit()
        }
    }

    @Test fun m28ScheduleRegistrationUsesCentralPolicyAndRejectsStaleContext(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(context)
        val defs=context.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val original=defs.getStringSet("definitions",null)?.toSet()
        val prefs=context.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE)
        val work=androidx.work.WorkManager.getInstance(context)
        val a=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        val synthetic=scene.copy(steps=listOf(ResidentialStep("light.a",true)),window=SceneWindow(0,1439,"UTC"))
        val now=System.currentTimeMillis()
        val tomorrow=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).plusDays(1)
        val plan=LightingSchedule(synthetic,720,setOf(tomorrow.dayOfWeek.value),now,android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(context))
        val secret="synthetic-schedule-contract".toCharArray()
        try{
            vault.revoke()
            assertTrue(defs.edit().putStringSet("definitions",setOf(ResidentialSceneStorage.encode(synthetic))).commit())
            val generation=vault.generation()
            val g=checkNotNull(a.issue(a.generation(),ProtectedScope.SCHEDULE_INSTALL,scheduleInstallTarget(plan,""),true,true))
            val live=a.securityContext();val before=prefs.all.toMap()
            for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
                assertFalse(vault.installAuthorized(plan,secret,"",generation,a,g,bad){true})
            }
            assertFalse(vault.installAuthorized(plan,secret,"",generation,a,null,live){true})
            assertFalse(vault.installAuthorized(plan,secret,"",generation,a,g,live){false})
            assertEquals(before,prefs.all)
            assertTrue(vault.installAuthorized(plan,secret,"",generation,a,g,live){true})
            assertTrue(vault.configured())
            val id=checkNotNull(prefs.getString("id",null))
            assertNull(vault.claim(id,plan))
            a.revoke(g)
            assertFalse(vault.installAuthorized(plan,secret,"",vault.generation(),a,g,live){true})
            vault.revoke(id)
            work.cancelUniqueWork("mmb-lighting-schedule").result.get(10,java.util.concurrent.TimeUnit.SECONDS)
            assertFalse(vault.configured())
        }finally{
            a.revokeAll();secret.fill('\u0000');vault.revoke()
            work.cancelUniqueWork("mmb-lighting-schedule").result.get(10,java.util.concurrent.TimeUnit.SECONDS)
            val edit=defs.edit()
            if(original==null)edit.remove("definitions")else edit.putStringSet("definitions",original)
            edit.commit()
        }
    }

    @Test fun realScheduleRegistrationReopensEncryptedRecordAndRevokesWorker(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vault=LightingScheduleVault(context)
        val defs=context.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val before=defs.getStringSet("definitions",null)?.toSet()
        val preferences=context.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE)
        val work=androidx.work.WorkManager.getInstance(context)
        val timeout=java.util.concurrent.TimeUnit.SECONDS
        val synthetic=scene.copy(steps=listOf(ResidentialStep("light.a",true)),window=SceneWindow(0,1439,"UTC"))
        val now=System.currentTimeMillis()
        val tomorrow=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).plusDays(1)
        val plan=LightingSchedule(synthetic,720,setOf(tomorrow.dayOfWeek.value),now,android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(context))
        val token="synthetic-worker-test-token".toCharArray()
        try{
            vault.revoke()
            assertTrue(defs.edit().putStringSet("definitions",setOf(ResidentialSceneStorage.encode(synthetic))).commit())
            assertTrue(vault.install(plan,token,"",vault.generation()){true})
            val id=checkNotNull(preferences.getString("id",null))
            assertTrue(vault.configured())
            assertTrue(vault.active(id))
            val reopened=checkNotNull(LightingScheduleVault(context).read(id))
            try{assertEquals(plan,reopened.plan);assertArrayEquals(token,reopened.secret)}finally{reopened.secret.fill('\u0000')}
            assertFalse(preferences.getString("encrypted","")!!.contains(String(token)))
            assertTrue(work.getWorkInfosForUniqueWork("mmb-lighting-schedule").get(10,timeout).any{!it.state.isFinished})
            // The fixture occurrence is tomorrow: no network operation is due.
            assertNull(vault.claim(id,plan))
            assertTrue(preferences.edit().putBoolean("ready",false).commit())
            assertFalse(vault.active(id))
            assertNull(vault.read(id))
            assertNull(vault.claim(id,plan))
            vault.revoke(id)
            work.cancelUniqueWork("mmb-lighting-schedule").result.get(10,timeout)
            assertFalse(vault.configured())
            assertTrue(work.getWorkInfosForUniqueWork("mmb-lighting-schedule").get(10,timeout).all{it.state.isFinished})
        }finally{
            token.fill('\u0000')
            vault.revoke()
            work.cancelUniqueWork("mmb-lighting-schedule").result.get(10,timeout)
            val edit=defs.edit()
            if(before==null)edit.remove("definitions") else edit.putStringSet("definitions",before)
            edit.commit()
        }
    }
}
