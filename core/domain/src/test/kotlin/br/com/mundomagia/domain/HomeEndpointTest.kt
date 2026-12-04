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
 @Test fun copiesCannotBypassValidatedNetworkTargets(){
    val home=checkNotNull(HomeEndpoint.parse("https://192.168.1.10","light.sala"))
    assertEquals("light.cozinha",home.copy(entity="light.cozinha").entity)
    assertFailsWith<IllegalArgumentException>{home.copy(base="https://example.com")}
    assertFailsWith<IllegalArgumentException>{home.copy(entity="lock.porta")}
    val tv=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,"192.168.1.10","a".repeat(64)))
    assertEquals("192.168.1.11",tv.copy(ip="192.168.1.11").ip)
    assertFailsWith<IllegalArgumentException>{tv.copy(ip="8.8.8.8")}
    assertFailsWith<IllegalArgumentException>{tv.copy(fingerprint="invalid")}
    val light=checkNotNull(LightTarget.parse(LightProvider.HOME_ASSISTANT,"https://192.168.1.10","light.sala"))
    assertEquals("light.cozinha",light.copy(resource="light.cozinha").resource)
    assertFailsWith<IllegalArgumentException>{light.copy(base="https://example.com")}
    assertFailsWith<IllegalArgumentException>{light.copy(resource="media_player.tv")}
    val diagnostic=checkNotNull(ResidentialDiagnosticEndpoint.parse("https://192.168.1.10","switch.plug"))
    assertEquals("climate.room",diagnostic.copy(entity="climate.room").entity)
    assertFailsWith<IllegalArgumentException>{diagnostic.copy(base="https://example.com")}
    assertFailsWith<IllegalArgumentException>{diagnostic.copy(entity="lock.porta")}
 }
 @Test fun explicitAuthorizationAndReadback(){
    val ep=HomeEndpoint.parse("https://192.168.1.10","light.sala")!!
    var writes=0;var reads=0;var observed="off"
    val fake=object:HomeTransport{override fun read(endpoint:HomeEndpoint):String{reads++;return observed};override fun power(endpoint:HomeEndpoint,on:Boolean):Boolean{writes++;return true}}
    var now=100L
    val authority=ProtectedSessionAuthority{now}
    val powerTarget=protectedActionTarget(ep.base,ep.entity,HomeOperation.TURN_ON.name)
    val badPin=authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,powerTarget,false,true)
    val noConfirmation=authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,powerTarget,true,false)
    assertNull(badPin);assertNull(noConfirmation)
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,badPin,fake).result)
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,noConfirmation,fake).result)
    assertEquals(0,writes)
    val grant=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,powerTarget,true,true))
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_OFF,authority,grant,fake).result)
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep.copy(entity="light.outra"),HomeOperation.TURN_ON,authority,grant,fake).result)
    assertEquals(HomeResult.REQUESTED_UNCONFIRMED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,grant,fake).result)
    assertEquals(1,writes);assertEquals(1,reads)
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,grant,fake).result)
    authority.revoke(grant)
    val readTarget=protectedActionTarget(ep.base,ep.entity,HomeOperation.READ.name)
    val read=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_READ,readTarget,true,true,10))
    observed="on";assertEquals(HomeResult.CONFIRMED,ExplicitHomeAction.execute(ep,HomeOperation.READ,authority,read,fake).result)
    now=110
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.READ,authority,read,fake).result)
    authority.revoke(read)
    val expired=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_READ,readTarget,true,true,10))
    now=120
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.READ,authority,expired,fake).result)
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
    val authority=ProtectedSessionAuthority{100L}
    val bound=protectedActionTarget(target.base,target.entity,HomeOperation.TURN_ON.name)
    val first=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,bound,true,true))
    val denied = ExplicitHomeAction.execute(target, HomeOperation.TURN_ON, authority, first, transport)
    assertEquals(HomeResult.UNSUPPORTED, denied.result)
    assertNull(denied.state)
    assertEquals(0, sends)
    authority.revoke(first)
    featureBits = 384L
    reported = "playing"
    val next=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,bound,true,true))
    val supported = ExplicitHomeAction.execute(target, HomeOperation.TURN_ON, authority, next, transport)
    assertEquals(HomeObservation(HomeResult.CONFIRMED, "playing"), supported)
    assertEquals(1, sends)
 }
 @Test fun revocationDuringReadbackDoesNotConfirmAnInFlightAction(){
    val ep=checkNotNull(HomeEndpoint.parse("https://192.168.1.10","light.sala"))
    val authority=ProtectedSessionAuthority{100L}
    val target=protectedActionTarget(ep.base,ep.entity,HomeOperation.TURN_ON.name)
    val grant=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,target,true,true))
    val transport=object:HomeTransport{
        override fun power(endpoint:HomeEndpoint,on:Boolean)=true
        override fun read(endpoint:HomeEndpoint):String{authority.revoke(grant);return "on"}
    }
    assertEquals(HomeResult.REQUESTED_UNCONFIRMED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,grant,transport).result)
 }
 @Test fun revocationDuringPowerRequestPreventsReadback(){
    val ep=checkNotNull(HomeEndpoint.parse("https://192.168.1.10","light.sala"))
    val authority=ProtectedSessionAuthority{100L}
    val target=protectedActionTarget(ep.base,ep.entity,HomeOperation.TURN_ON.name)
    val grant=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,target,true,true))
    var reads=0
    val transport=object:HomeTransport{
        override fun power(endpoint:HomeEndpoint,on:Boolean):Boolean{authority.revoke(grant);return true}
        override fun read(endpoint:HomeEndpoint):String{reads++;return "on"}
    }
    assertEquals(HomeResult.REQUESTED_UNCONFIRMED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,grant,transport).result)
    assertEquals(0,reads)
 }
}
