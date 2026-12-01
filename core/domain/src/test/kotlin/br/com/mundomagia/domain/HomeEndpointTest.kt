package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class HomeEndpointTest {
 @Test fun allowsOnlyPrivateTlsLiteralAndSafeDomains(){
    assertNotNull(HomeEndpoint.parse("https://192.168.1.10:8123","light.sala"))
    assertNotNull(HomeEndpoint.parse("https://10.0.0.1","media_player.tv"))
    for(url in listOf("http://192.168.1.10","https://example.com","https://127.0.0.1","https://192.168.1.10@evil.com","https://192.168.1.10/api","https://8.8.8.8","https://192.168.1.10?x=y"))assertNull(HomeEndpoint.parse(url,"light.sala"))
    assertNull(HomeEndpoint.parse("https://192.168.1.10","lock.porta"))
 }
 @Test fun explicitAuthorizationAndReadback(){
    val ep=HomeEndpoint.parse("https://192.168.1.10","light.sala")!!
    var writes=0;var reads=0;var observed="off"
    val fake=object:HomeTransport{override fun read(endpoint:HomeEndpoint):String{reads++;return observed};override fun power(endpoint:HomeEndpoint,on:Boolean):Boolean{writes++;return true}}
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,false,true,fake).result)
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,true,false,fake).result)
    assertEquals(0,writes)
    assertEquals(HomeResult.REQUESTED_UNCONFIRMED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,true,true,fake).result)
    assertEquals(1,writes);assertEquals(1,reads)
    observed="on";assertEquals(HomeResult.CONFIRMED,ExplicitHomeAction.execute(ep,HomeOperation.READ,true,true,fake).result)
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,true,true,fake){false}.result)
    assertEquals(1,writes)
 }
 @Test fun tvWithoutWakeSupportDoesNotSendAPowerRequest() {
    val target = checkNotNull(HomeEndpoint.parse("https://192.168.1.10", "media_player.tv"))
    var featureBits = 256L
    var reported = "off"
    var sends = 0
    val transport = object : HomeTransport {
        override fun read(endpoint: HomeEndpoint) = reported
        override fun power(endpoint: HomeEndpoint, on: Boolean): Boolean { sends++; return true }
        override fun tvPowerSupport(endpoint: HomeEndpoint, on: Boolean) =
            TvPowerCapabilities.support("tv", featureBits, on)
    }
    val denied = ExplicitHomeAction.execute(target, HomeOperation.TURN_ON, true, true, transport)
    assertEquals(HomeResult.UNSUPPORTED, denied.result)
    assertNull(denied.state)
    assertEquals(0, sends)
    featureBits = 384L
    reported = "playing"
    val supported = ExplicitHomeAction.execute(target, HomeOperation.TURN_ON, true, true, transport)
    assertEquals(HomeObservation(HomeResult.CONFIRMED, "playing"), supported)
    assertEquals(1, sends)
 }
}
