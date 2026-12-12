package br.com.mundomagia.app

import android.os.SystemClock
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assume.assumeTrue
import okhttp3.tls.HandshakeCertificates
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID

/** Real Room, PIN vault, scene codec, authority and HA HTTPS. IMU is synthetic. */
@RunWith(AndroidJUnit4::class)
class PersonalResidentialAssociationIntegrationTest {
    @Test fun optInPersistedSpellDispatchesOneRealHaWriteAndRejectsChangedOrAbsentProvider()=runBlocking {
        assumeTrue("Dedicated Home Assistant fixture only",InstrumentationRegistry.getArguments().getString("mmbPersonalAssociation")=="true")
        val inst=InstrumentationRegistry.getInstrumentation()
        val ctx=inst.targetContext.applicationContext
        val cert=inst.context.assets.open("mmb-ha-ci.pem").use{CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate}
        val tls=HandshakeCertificates.Builder().addTrustedCertificate(cert).build()
        val secret=inst.context.assets.open("mmb-ha-ci-token.txt").bufferedReader().use{it.readText().trim().toCharArray()}
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val profile=UUID.randomUUID().toString()
        val spell=PersonalSpell(UUID.randomUUID().toString(),profile,"Estrela Serena",LabGesture.UP,LabGesture.DOWN,PersonalEffect.STAR)
        val pin="815703".toCharArray()
        val vault=ParentPinVault(ctx,"int122-"+UUID.randomUUID())
        val base="https://10.0.2.2:8444"
        val endpoint=checkNotNull(HomeEndpoint.parse(base,"light.mmb_fixture_light"))
        val readback=HomeAssistantTransport(secret,{true},tls,null)
        val wall=java.time.Instant.parse("2026-12-07T15:00:00Z").toEpochMilli()
        val calibration=PhysicalImuCalibration(listOf(0.0,0.0,0.0),listOf(0.0,0.0,1000.0),10.0)
        fun capture(direction:Int,start:Long,amplitude:Int):TimedImuFeature {
            val raw=List(36){i->ImuSample(direction*(i-4).coerceAtLeast(0)*amplitude,0,0,0,0,1000)}
            val packets=IndexedImuCapture()
            raw.chunked(12).forEachIndexed{index,packet->packets.append(CasterReport.Imu(index*12,packet),true,start+50+index*120L)}
            return checkNotNull(packets.finishTimed(calibration))
        }
        val model=PhysicalTemplateModel(1,LabGesture.entries.associateWith{g->when(g){
            LabGesture.UP->capture(1,1000,90).feature
            LabGesture.DOWN->capture(-1,1000,90).feature
            else->ImuFeature(List(96){-.9})
        }},calibration)
        fun count():Int{
            val c=java.net.URL("$base/api/states/counter.mmb_fixture_commands").openConnection(java.net.Proxy.NO_PROXY) as javax.net.ssl.HttpsURLConnection
            try{c.sslSocketFactory=tls.sslSocketFactory();c.instanceFollowRedirects=false;c.connectTimeout=5000;c.readTimeout=5000
                c.setRequestProperty("Authorization","Bearer "+String(secret));assertEquals(200,c.responseCode)
                return JSONObject(c.inputStream.bufferedReader().use{it.readText()}).getString("state").toInt()
            }finally{c.disconnect()}
        }
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime).apply{bindProfile(profile)}
        val definitions=ctx.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val previousDefinitions=definitions.getStringSet("definitions",null)?.toSet()
        val sceneVault=LightingScheduleVault(ctx)
        try{
            sceneVault.revoke()
            assertTrue(definitions.edit().putStringSet("definitions",emptySet()).commit())
            db.dao().createProfile(ProfileRow(profile,"Aprendiz","RIGHT"))
            assertTrue(vault.enroll(pin.copyOf(),pin.copyOf()))
            val start=SystemClock.elapsedRealtime()
            val enrollment=PersonalEnrollment(spell,start)
            val cal=MotionCalibrator.calibrate(profile,Source.SIMULATED,TrajectoryRecognizer.stillFixture(start))
            for(g in listOf(spell.first,spell.second,spell.first,spell.second)){
                val candidate=TrajectoryRecognizer.recognize(TrajectoryRecognizer.fixture(g,profile,start),cal,start,.85)
                assertTrue(enrollment.submit(candidate,Source.SIMULATED,start,profile))
            }
            assertTrue(PersonalSpellStore.enroll(db,enrollment,profile,vault,pin.copyOf(),SystemClock::elapsedRealtime){true})
            val current=db.dao().personalSpells(profile).map(PersonalSpellStore::checked)
            assertEquals(listOf(spell),current)
            val s=ResidentialScene("Cena pessoal",SceneProvider.HA,base,listOf(ResidentialStep(endpoint.entity,true)),
                SceneWindow(0,1439,"UTC"),PersonalResidentialAssociation.reference(spell),UUID.randomUUID().toString(),1,profile)
            val initial=readback.read(endpoint)
            assertTrue(initial=="on"||initial=="off")
            val scene=s.copy(steps=listOf(ResidentialStep(endpoint.entity,initial=="off")))
            val editTarget=sceneEditTarget(emptyList(),listOf(scene))
            val editGrant=checkNotNull(authority.issue(authority.generation(),ProtectedScope.SCENE_EDIT,editTarget,vault.verify(pin.copyOf()),true))
            try{assertTrue(sceneVault.replaceSceneDefinitionsAuthorized(emptyList(),listOf(scene),authority,editGrant,authority.securityContext()))}
            finally{authority.revoke(editGrant)}
            val raw=checkNotNull(definitions.getStringSet("definitions",null)).single()
            assertEquals(4,JSONObject(raw).getInt("version"))
            assertEquals(scene,ResidentialSceneStorage.decode(raw))
            assertTrue(runCatching{ResidentialSceneStorage.decode(JSONObject(raw).put("version",3).toString())}.isFailure)
            assertFalse(PersonalResidentialAssociation.matches(scene,spell,false,current))
            assertFalse(PersonalResidentialAssociation.matches(scene,spell,true,null))
            assertFalse(PersonalResidentialAssociation.matches(scene,spell,true,listOf(spell.copy(name="Brilho Sereno"))))
            val before=count()
            val original=authority.securityContext()
            val caster=checkNotNull(authority.issue(original.generation,ProtectedScope.CASTER_LAB,"int122-caster",vault.verify(pin.copyOf()),true))
            val fence=PhysicalLinkFence(authority).also{check(it.bind(caster))}
            val watch=checkNotNull(authority.watchForContext(caster,ProtectedScope.CASTER_LAB,"int122-caster",original){})
            try{
                val attempt=checkNotNull(GestureSpellSession.physicalPersonal(authority,original,SystemClock.elapsedRealtime(),.85,caster,"int122-caster",17,"fixture",1,model,current))
                for(direction in listOf(1,-1)){
                    val feature=capture(direction,SystemClock.elapsedRealtime(),100)
                    while(SystemClock.elapsedRealtime()<feature.lastPacketAt)SystemClock.sleep(10)
                    assertEquals(if(direction>0)LabGesture.UP else LabGesture.DOWN,attempt.imu(feature,model,SystemClock.elapsedRealtime()))
                }
                val intent=checkNotNull(attempt.finishPhysical(SystemClock.elapsedRealtime()))
                assertEquals(spell,intent.personalSpell)
                assertEquals(before,count())
                val live=db.dao().personalSpells(profile).map(PersonalSpellStore::checked)
                val grant=checkNotNull(authority.handoffPhysicalScene(intent,ResidentialSceneStorage.decode(raw),"",17,"fixture",1,vault.verify(pin.copyOf()),true,wall,true,live))
                val bound=residentialExecutionTarget(scene,false,"")
                val active={authority.decisionForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,bound,original)==PolicyDecision.ALLOW}
                val ha=HomeAssistantTransport(secret,active,tls,HomeRequestGate(authority,grant,ProtectedScope.RESIDENTIAL_SCENE,bound,original))
                val port=object:ResidentialPort{
                    override fun read(step:ResidentialStep)=ha.readPowerForScene(endpoint,step.on)
                    override fun write(step:ResidentialStep)=ha.power(endpoint,step.on)
                }
                val execution=ResidentialGrant(scene,SystemClock.elapsedRealtime()).executeDelivered(ResidentialAdapterDelivery.forScene(scene,port),true,true,SystemClock::elapsedRealtime,{wall},authority,grant,false,"",original,false,active)
                assertEquals(HomeResult.CONFIRMED,execution.steps.single().result.result)
                assertEquals(before+1,count())
                assertEquals(if(scene.steps.single().on)"on" else "off",readback.read(endpoint))
                assertNull(authority.handoffPhysicalScene(intent,scene,"",17,"fixture",1,true,true,wall,true,live))
                assertTrue(authority.revalidatePersonalScene(grant,true,PersonalCatalogueSource.observe(db,profile,true).first()))
                assertTrue(PersonalSpellStore.revoke(db,spell,profile,vault,pin.copyOf()){true})
                val removed=PersonalCatalogueSource.observe(db,profile,true).first()
                assertEquals(emptyList<PersonalSpell>(),removed)
                assertFalse(authority.revalidatePersonalScene(grant,true,removed))
                assertFalse(active())
                assertFalse(ha.power(endpoint,!scene.steps.single().on))
                fence.lose()
                assertEquals(before+1,count())
            }finally{watch.close()}
        }finally{
            authority.revokeAll();secret.fill('\u0000');pin.fill('\u0000')
            try{
                sceneVault.revoke()
                val edit=definitions.edit()
                if(previousDefinitions==null)edit.remove("definitions")else edit.putStringSet("definitions",previousDefinitions)
                check(edit.commit())
            }finally{db.close()}
        }
        Unit
    }
}
