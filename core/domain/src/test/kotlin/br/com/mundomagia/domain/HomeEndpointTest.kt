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
}
