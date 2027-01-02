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
 /** copy() is private like the constructor. Even forced open, the constructor still checks the target. */
 private inline fun <reified T:Any> forced(vararg values:Any):T=
    try{T::class.java.declaredConstructors.single{it.parameterCount==values.size}.apply{isAccessible=true}.newInstance(*values) as T}
    catch(e:java.lang.reflect.InvocationTargetException){throw e.targetException}
 private inline fun <reified T:Any> copyIsPrivate(){
    val copies=T::class.java.declaredMethods.filter{it.name.startsWith("copy")&&!it.isSynthetic}
    assertTrue(copies.isNotEmpty()&&copies.all{java.lang.reflect.Modifier.isPrivate(it.modifiers)},T::class.java.name)
 }
 @Test fun copiesCannotBypassValidatedNetworkTargets(){
    copyIsPrivate<HomeEndpoint>();copyIsPrivate<NativeTvEndpoint>();copyIsPrivate<LightTarget>();copyIsPrivate<ResidentialDiagnosticEndpoint>()
    val base="https://192.168.1.10";val print="a".repeat(64);val lg=NativeTvBrand.LG_WEBOS;val ha=LightProvider.HOME_ASSISTANT
    assertEquals("light.cozinha",forced<HomeEndpoint>(base,"light.cozinha").entity)
    assertFailsWith<IllegalArgumentException>{forced<HomeEndpoint>("https://example.com","light.sala")}
    assertFailsWith<IllegalArgumentException>{forced<HomeEndpoint>(base,"lock.porta")}
    assertEquals("192.168.1.11",forced<NativeTvEndpoint>(lg,"192.168.1.11",print).ip)
    assertFailsWith<IllegalArgumentException>{forced<NativeTvEndpoint>(lg,"8.8.8.8",print)}
    assertFailsWith<IllegalArgumentException>{forced<NativeTvEndpoint>(lg,"192.168.1.10","invalid")}
    assertEquals("light.cozinha",forced<LightTarget>(ha,base,"light.cozinha").resource)
    assertFailsWith<IllegalArgumentException>{forced<LightTarget>(ha,"https://example.com","light.sala")}
    assertFailsWith<IllegalArgumentException>{forced<LightTarget>(ha,base,"media_player.tv")}
    assertEquals("climate.room",forced<ResidentialDiagnosticEndpoint>(base,"climate.room").entity)
    assertFailsWith<IllegalArgumentException>{forced<ResidentialDiagnosticEndpoint>("https://example.com","switch.plug")}
    assertFailsWith<IllegalArgumentException>{forced<ResidentialDiagnosticEndpoint>(base,"lock.porta")}
 }
 @Test fun explicitAuthorizationAndReadback(){
    val ep=HomeEndpoint.parse("https://192.168.1.10","light.sala")!!
    var writes=0;var reads=0;var observed="off"
    val fake=object:HomeTransport{override fun read(endpoint:HomeEndpoint):String{reads++;return observed};override fun power(endpoint:HomeEndpoint,on:Boolean):Boolean{writes++;return true}}
    var now=100L
    val authority=ProtectedSessionAuthority{now}
    val powerTarget=protectedActionTarget(ep.base,ep.entity,HomeOperation.TURN_ON.name)
    val noConfirmation=authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,powerTarget,explicit=false)
    assertNull(noConfirmation)
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,noConfirmation,fake).result)
    assertEquals(0,writes)
    val grant=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,powerTarget,true,true))
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_OFF,authority,grant,fake).result)
    assertEquals(HomeResult.BLOCKED,ExplicitHomeAction.execute(checkNotNull(HomeEndpoint.parse(ep.base,"light.outra")),HomeOperation.TURN_ON,authority,grant,fake).result)
    assertEquals(HomeResult.REQUESTED_UNCONFIRMED,ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,grant,fake,{}).result)
    assertEquals(1,writes);assertEquals(LateReport.LOOKS,reads)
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
 @Test fun aLampThatAnswersLateIsConfirmedWithoutASecondOrder(){
    val ep=checkNotNull(HomeEndpoint.parse("https://192.168.1.10","light.sala"))
    val authority=ProtectedSessionAuthority{100L};var writes=0;var reads=0
    val grant=assertNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,protectedActionTarget(ep.base,ep.entity,HomeOperation.TURN_ON.name),true,true))
    val transport=object:HomeTransport{
        override fun power(endpoint:HomeEndpoint,on:Boolean):Boolean{writes++;return true}
        override fun read(endpoint:HomeEndpoint)=if(++reads<3)"off" else "on"
    }
    assertEquals(HomeObservation(HomeResult.CONFIRMED,"on"),ExplicitHomeAction.execute(ep,HomeOperation.TURN_ON,authority,grant,transport,{}))
    assertEquals(1,writes);assertEquals(3,reads)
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
