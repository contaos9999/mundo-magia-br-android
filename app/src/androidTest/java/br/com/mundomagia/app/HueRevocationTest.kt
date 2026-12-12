package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HueRevocationTest {
    @Test fun pinnedHueWriteCannotConfirmOrRepeatAfterCentralRevocation() {
        val resource=UUID.randomUUID().toString()
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}
            .filterIsInstance<Inet4Address>().firstOrNull{LightTarget.parse(LightProvider.PHILIPS_HUE,"https://"+it.hostAddress,resource)!=null})
        val cert=HeldCertificate.Builder().commonName("isolated Hue fixture").rsa2048().build()
        val fingerprint=MessageDigest.getInstance("SHA-256").digest(cert.certificate.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
        val tls=HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext()
        val workers=Executors.newFixedThreadPool(2);val arrived=CountDownLatch(1);val release=CountDownLatch(1)
        val authority=ProtectedSessionAuthority{android.os.SystemClock.elapsedRealtime()}
        val key="local-hue-fixture".toCharArray()
        try{
            (tls.serverSocketFactory.createServerSocket(0,1,local) as SSLServerSocket).use{server->
                server.soTimeout=6000
                val target=checkNotNull(LightTarget.parse(LightProvider.PHILIPS_HUE,"https://"+local.hostAddress+":"+server.localPort,resource))
                val scope=ProtectedScope.RESIDENTIAL_SCENE
                val bound=protectedActionTarget(target.provider.name,target.base,target.resource,"ON",fingerprint)
                val grant=checkNotNull(authority.issue(authority.generation(),scope,bound,true,true))
                assertTrue(authority.beginOnce(grant,scope,bound))
                val adapter=HueLightAdapter(key,fingerprint,{true},HomeRequestGate(authority,grant,scope,bound))
                val receiver=workers.submit<Boolean>{
                    (server.accept() as SSLSocket).use{socket->
                        socket.soTimeout=5000;socket.startHandshake()
                        val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                        check(reader.readLine()?.startsWith("PUT /clip/v2/resource/light/"+resource+" ")==true)
                        var length=-1
                        while(true){
                            val line=reader.readLine()?:error("Incomplete HTTP")
                            if(line.isEmpty())break
                            if(line.substringBefore(':').equals("Content-Length",true))length=line.substringAfter(':').trim().toInt()
                        }
                        check(length in 1..256);val body=CharArray(length);var offset=0
                        while(offset<body.size){val n=reader.read(body,offset,body.size-offset);check(n>0);offset+=n}
                        check(org.json.JSONObject(String(body)).getJSONObject("on").getBoolean("on"))
                        arrived.countDown();check(release.await(5,TimeUnit.SECONDS))
                        val json=org.json.JSONObject().put("errors",org.json.JSONArray()).put("data",org.json.JSONArray()
                            .put(org.json.JSONObject().put("rid",resource).put("rtype","light"))).toString()
                        runCatching{
                            val data=json.toByteArray(Charsets.UTF_8)
                            socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: "+data.size+"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                            socket.outputStream.write(data);socket.outputStream.flush()
                        }
                    }
                    server.soTimeout=900
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                val result=workers.submit<Boolean>{adapter.set(target,true)}
                assertTrue("authorized PUT did not reach pinned fixture",arrived.await(8,TimeUnit.SECONDS))
                authority.revoke(grant)
                assertFalse(result.get(3,TimeUnit.SECONDS))
                assertFalse(adapter.set(target,true))
                assertNull(adapter.read(target))
                release.countDown()
                assertTrue("unexpected follow-up request",receiver.get(5,TimeUnit.SECONDS))
            }
        }finally{authority.revokeAll();release.countDown();workers.shutdownNow();key.fill('\u0000')}
    }
    /** Independent vendor route: real pinned TLS/CLIP exchange on a software
     * fixture. HA/Matter absence is a controlled delivery condition, not
     * physical manufacturer certification. Each route requires its own grant. */
    @Test fun unavailablePrimaryRoutesDoNotPreventExplicitDirectHueAndNeverReplay(){
        val resource=UUID.randomUUID().toString()
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}
            .filterIsInstance<Inet4Address>().firstOrNull{LightTarget.parse(LightProvider.PHILIPS_HUE,"https://"+it.hostAddress,resource)!=null})
        val cert=HeldCertificate.Builder().commonName("isolated direct light fixture").rsa2048().build()
        val fingerprint=MessageDigest.getInstance("SHA-256").digest(cert.certificate.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
        val tls=HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext()
        val workers=Executors.newSingleThreadExecutor()
        val authority=ProtectedSessionAuthority{android.os.SystemClock.elapsedRealtime()}
        val key="local-hue-route-fixture".toCharArray()
        val window=SceneWindow(0,1439,"UTC")
        try{
            for(provider in listOf(SceneProvider.HA,SceneProvider.MATTER_HA)){
                val s=ResidentialScene("Indisponível",provider,"https://"+local.hostAddress,listOf(ResidentialStep("light.fixture",true)),window)
                val bound=residentialExecutionTarget(s,false,"")
                val g=checkNotNull(authority.issue(authority.generation(),ProtectedScope.RESIDENTIAL_SCENE,bound,true,true))
                val result=ResidentialGrant(s,android.os.SystemClock.elapsedRealtime()).executeDelivered(
                    ResidentialAdapterDelivery.forScene(s,null),true,true,android.os.SystemClock::elapsedRealtime,{0L},authority,g,false,"",authority.securityContext()){true}
                assertEquals(1,result.remaining)
                authority.revoke(g)
            }
            (tls.serverSocketFactory.createServerSocket(0,1,local) as SSLServerSocket).use{server->
                server.soTimeout=6000
                val target=checkNotNull(LightTarget.parse(LightProvider.PHILIPS_HUE,"https://"+local.hostAddress+":"+server.localPort,resource))
                val scene=ResidentialScene("Direta",SceneProvider.HUE,target.base,listOf(ResidentialStep(resource,true)),window)
                val access=ProtectedScope.RESIDENTIAL_SCENE
                val bound=residentialExecutionTarget(scene,false,fingerprint)
                val g=checkNotNull(authority.issue(authority.generation(),access,bound,true,true))
                val original=authority.securityContext()
                val active={authority.decisionForContext(g,access,bound,original)==PolicyDecision.ALLOW}
                val adapter=HueLightAdapter(key,fingerprint,active,HomeRequestGate(authority,g,access,bound,original))
                val receiver=workers.submit<Boolean>{
                    var on=false
                    for(method in listOf("GET","PUT","GET")){
                        (server.accept() as SSLSocket).use{socket->
                            socket.soTimeout=5000;socket.startHandshake()
                            val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                            check(reader.readLine()?.startsWith("$method /clip/v2/resource/light/$resource ")==true)
                            var length=0;var authorized=false
                            while(true){
                                val line=reader.readLine()?:error("Incomplete HTTP")
                                if(line.isEmpty())break
                                if(line.substringBefore(':').equals("Content-Length",true))length=line.substringAfter(':').trim().toInt()
                                if(line.substringBefore(':').equals("hue-application-key",true))authorized=line.substringAfter(':').trim()==String(key)
                            }
                            check(authorized)
                            val item=org.json.JSONObject()
                            if(method=="PUT"){
                                check(length in 1..256)
                                val body=CharArray(length);var offset=0
                                while(offset<body.size){val n=reader.read(body,offset,body.size-offset);check(n>0);offset+=n}
                                on=org.json.JSONObject(String(body)).getJSONObject("on").getBoolean("on");check(on)
                                item.put("rid",resource).put("rtype","light")
                            }else item.put("id",resource).put("on",org.json.JSONObject().put("on",on))
                            val json=org.json.JSONObject().put("errors",org.json.JSONArray()).put("data",org.json.JSONArray().put(item)).toString().toByteArray(Charsets.UTF_8)
                            socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: "+json.size+"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                            socket.outputStream.write(json);socket.outputStream.flush()
                        }
                    }
                    server.soTimeout=900
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                val port=object:ResidentialPort{
                    override fun read(step:ResidentialStep)=adapter.read(target)
                    override fun write(step:ResidentialStep)=adapter.set(target,step.on)
                }
                val delivery=ResidentialAdapterDelivery.forScene(scene,port)
                val executor=ResidentialGrant(scene,android.os.SystemClock.elapsedRealtime())
                // Exercise the actual M31 route with incompatible/absent contracts before
                // the only valid TLS exchange. The peer checks the exact GET/PUT/GET sequence.
                for(invalid in listOf(null,delivery.copy(schemaVersion=0),delivery.copy(schemaVersion=2),
                    delivery.copy(port=null),delivery.copy(provider=SceneProvider.HA),
                    delivery.copy(base="https://192.168.1.9"),delivery.copy(steps=listOf(ResidentialStep(resource,false))))){
                    val denied=executor.executeDelivered(invalid,true,true,android.os.SystemClock::elapsedRealtime,{0L},
                        authority,g,false,fingerprint,original,active=active)
                    assertEquals(1,denied.remaining);assertTrue(denied.steps.isEmpty())
                }
                val report=executor.executeDelivered(delivery,true,true,android.os.SystemClock::elapsedRealtime,{0L},authority,g,false,fingerprint,original,active=active)
                assertEquals(HomeObservation(HomeResult.CONFIRMED,"on"),report.steps.single().result)
                assertEquals(0,report.remaining)
                assertEquals(1,executor.executeDelivered(delivery,true,true,android.os.SystemClock::elapsedRealtime,{0L},authority,g,false,fingerprint,original,active=active).remaining)
                authority.revoke(g)
                assertTrue("Unexpected follow-up direct request",receiver.get(8,TimeUnit.SECONDS))
            }
        }finally{authority.revokeAll();workers.shutdownNow();key.fill('\u0000')}
    }

    @Test fun revokedRegistryGrantCannotStartLookup(){
        val authority=ProtectedSessionAuthority{100L}
        val endpoint=checkNotNull(HomeEndpoint.parse("https://192.168.100.25","light.sala"))
        val scope=ProtectedScope.RESIDENTIAL_SCENE
        val bound=protectedActionTarget(endpoint.base,endpoint.entity,"READ")
        val grant=checkNotNull(authority.issue(authority.generation(),scope,bound,true,true))
        authority.revoke(grant)
        val key="local-registry-fixture".toCharArray()
        try{
            assertFalse(MatterRegistry.verifyEntity(endpoint.base,endpoint.entity,"matter",key,{true},HomeRequestGate(authority,grant,scope,bound)))
        }finally{key.fill('\u0000')}
    }
}
