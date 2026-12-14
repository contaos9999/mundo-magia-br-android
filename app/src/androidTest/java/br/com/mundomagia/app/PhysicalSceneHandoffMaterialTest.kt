package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real TLS request/response observation; IMU packets, model and PIN verdict are fixtures. */
@RunWith(AndroidJUnit4::class)
class PhysicalSceneHandoffMaterialTest {
    private class Fixture {
        val clock=AtomicLong(10_000)
        val authority=ProtectedSessionAuthority(clock::get).apply{bindProfile("physical-fixture")}
        val original=authority.securityContext()
        val casterTarget="caster-fixture"
        val caster=checkNotNull(authority.issue(original.generation,ProtectedScope.CASTER_LAB,casterTarget,true,true))
        val fence=PhysicalLinkFence(authority).also{check(it.bind(caster))}
        val watch=checkNotNull(authority.watchForContext(caster,ProtectedScope.CASTER_LAB,casterTarget,original){})
        fun intent():PhysicalGestureIntent {
            val start=clock.get()
            val session=checkNotNull(GestureSpellSession.physicalOfficial(authority,original,start,.85,caster,casterTarget,17,"binding",1))
            val raw=List(36){i->ImuSample((i-4).coerceAtLeast(0)*100,0,0,0,0,1000)}
            val capture=IndexedImuCapture()
            raw.chunked(12).forEachIndexed{index,packet->
                capture.append(CasterReport.Imu(index*12,packet),true,start+50+index*120)
            }
            val calibration=PhysicalImuCalibration(listOf(0.0,0.0,0.0),listOf(0.0,0.0,1000.0),10.0)
            val feature=checkNotNull(capture.finishTimed(calibration))
            val model=PhysicalTemplateModel(1,LabGesture.entries.associateWith{
                if(it==LabGesture.UP)feature.feature else ImuFeature(List(96){-.9})
            })
            clock.set(start+500)
            assertEquals(LabGesture.UP,session.imu(feature,model,clock.get()))
            return checkNotNull(session.finishPhysical(clock.get())).also{assertEquals("lumos",it.spellId)}
        }
        fun handoff(intent:PhysicalGestureIntent,scene:ResidentialScene,wall:Long)=
            authority.handoffPhysicalScene(intent,scene,"",17,"binding",1,true,true,wall)
    }

    @Test fun imuFixtureHandoffDispatchesOneExactTlsEffectAndDisconnectBlocksReplay(){
        val entity="light.mmb_physical_fixture"
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}
            .filterIsInstance<Inet4Address>().firstOrNull{HomeEndpoint.parse("https://"+it.hostAddress,entity)!=null})
        val host=checkNotNull(local.hostAddress)
        val certificate=HeldCertificate.Builder().commonName("IMU scene fixture").rsa2048()
            .addSubjectAlternativeName(host).build()
        val clientTls=HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
        val executor=Executors.newSingleThreadExecutor()
        val secret="synthetic-imu-scene".toCharArray()
        val wall=Instant.parse("2026-12-07T15:00:00Z").toEpochMilli()
        try {
            (serverTls.serverSocketFactory.createServerSocket(0,1,local) as SSLServerSocket).use{server->
                server.soTimeout=8000
                val base="https://$host:"+server.localPort
                val endpoint=checkNotNull(HomeEndpoint.parse(base,entity))
                val scene=ResidentialScene("IMU scene",SceneProvider.HA,base,
                    listOf(ResidentialStep(entity,true)),SceneWindow(0,1439,"UTC"),"lumos")
                val target=residentialExecutionTarget(scene,false,"")
                val scope=ProtectedScope.RESIDENTIAL_SCENE
                val peer=executor.submit<Boolean>{
                    val exchanges=listOf(
                        ("GET "+endpoint.statePath) to JSONObject().put("entity_id",entity).put("state","off").toString(),
                        ("POST "+endpoint.powerPath(true)) to "",
                        ("GET "+endpoint.statePath) to JSONObject().put("entity_id",entity).put("state","on").toString(),
                    )
                    for((request,payload) in exchanges){
                        (server.accept() as SSLSocket).use{socket->
                            socket.soTimeout=5000;socket.startHandshake()
                            val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                            check(reader.readLine()?.startsWith(request+" ")==true)
                            var bearer=false
                            var length=0
                            while(true){
                                val line=reader.readLine()?:error("Incomplete request")
                                if(line.isEmpty())break
                                if(line.substringBefore(':').equals("Authorization",true))bearer=line.substringAfter(':').trim()=="Bearer "+String(secret)
                                if(line.substringBefore(':').equals("Content-Length",true))length=line.substringAfter(':').trim().toInt()
                            }
                            check(bearer)
                            if(request.startsWith("POST ")){
                                check(length in 1..256)
                                val body=CharArray(length)
                                var at=0
                                while(at<body.size){val count=reader.read(body,at,body.size-at);check(count>0);at+=count}
                                check(JSONObject(String(body)).getString("entity_id")==entity)
                            }else check(length==0)
                            val bytes=payload.toByteArray(Charsets.UTF_8)
                            socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: "+bytes.size+"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                            socket.outputStream.write(bytes);socket.outputStream.flush()
                        }
                    }
                    server.soTimeout=1500
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                fun execute(f:Fixture,g:ProtectedSessionAuthority.Grant):SceneExecution{
                    val active={f.authority.decisionForContext(g,scope,target,f.original)==PolicyDecision.ALLOW}
                    val ha=HomeAssistantTransport(secret,active,clientTls,HomeRequestGate(f.authority,g,scope,target,f.original))
                    val port=object:ResidentialPort{
                        override fun read(step:ResidentialStep)=ha.readPowerForScene(checkNotNull(HomeEndpoint.parse(base,step.resource)),step.on)
                        override fun write(step:ResidentialStep)=ha.power(checkNotNull(HomeEndpoint.parse(base,step.resource)),step.on)
                    }
                    return ResidentialGrant(scene,f.clock.get()).executeAuthorized(true,true,port,f.clock::get,{wall},
                        f.authority,g,false,"",f.original,false,active)
                }
                val lost=Fixture()
                val lostIntent=lost.intent()
                val lostGrant=checkNotNull(lost.handoff(lostIntent,scene,wall))
                lost.fence.lose()
                assertEquals(1,execute(lost,lostGrant).remaining)
                assertNull(lost.handoff(lostIntent,scene,wall))
                lost.watch.close()

                val live=Fixture()
                val intent=live.intent()
                val grant=checkNotNull(live.handoff(intent,scene,wall))
                assertFalse(live.authority.allows(live.caster,ProtectedScope.CASTER_LAB,live.casterTarget))
                live.watch.close()
                val report=execute(live,grant)
                assertEquals(HomeResult.CONFIRMED,report.steps.single().result.result)
                assertEquals(0,report.remaining)
                assertEquals(1,execute(live,grant).remaining)
                assertNull(live.handoff(intent,scene,wall))
                live.fence.lose()
                assertEquals(1,execute(live,grant).remaining)
                assertTrue("Unexpected or repeated physical request",peer.get(5,TimeUnit.SECONDS))
            }
        }finally{secret.fill('\u0000');executor.shutdownNow()}
    }
}
