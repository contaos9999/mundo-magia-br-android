package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class ProtectedSessionAuthorityTest{
 @Test fun centralGenerationBindsScopeTargetPinAndMonotonicExpiry(){
    var now=100L
    val a=ProtectedSessionAuthority{now}
    val e=a.revokeAll()
    assertNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",false,true))
    assertNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",true,false))
    assertNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",true,true,120001))
    val g=assertNotNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",true,true,100))
    assertTrue(a.allows(g,ProtectedScope.MATTER_LIGHT,"light:a"))
    assertFalse(a.allows(g,ProtectedScope.MATTER_LIGHT,"light:b"))
    assertFalse(a.allows(g,ProtectedScope.MATTER_READ,"light:a"))
    assertNull(a.issue(e,ProtectedScope.LAN_DUEL,"profile",true,true))
    now=99;assertFalse(a.allows(g,ProtectedScope.MATTER_LIGHT,"light:a"))
    now=200;assertFalse(a.allows(g,ProtectedScope.MATTER_LIGHT,"light:a"))
    val next=a.revokeAll()
    assertNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",true,true))
    val newer=assertNotNull(a.issue(next,ProtectedScope.LAN_DUEL,"profile",true,true))
    a.revoke(g);assertTrue(a.allows(newer,ProtectedScope.LAN_DUEL,"profile"))
    a.revokeAll();assertFalse(a.allows(newer,ProtectedScope.LAN_DUEL,"profile"))
 }
 @Test fun backgroundGrantIsRevokedBeforeUiRecomposition(){
    val a=ProtectedSessionAuthority{100}
    val g=assertNotNull(a.issue(a.generation(),ProtectedScope.LAN_DUEL,"profile",true,true))
    val ready=java.util.concurrent.CountDownLatch(1)
    val resume=java.util.concurrent.CountDownLatch(1)
    val pool=java.util.concurrent.Executors.newSingleThreadExecutor()
    try{
        val allowed=pool.submit<Boolean>{ready.countDown();resume.await();a.allows(g,ProtectedScope.LAN_DUEL,"profile")}
        assertTrue(ready.await(2,java.util.concurrent.TimeUnit.SECONDS))
        a.revokeAll();resume.countDown()
        assertFalse(allowed.get(2,java.util.concurrent.TimeUnit.SECONDS))
    }finally{resume.countDown();pool.shutdownNow()}
 }

 @Test fun dispatchRejectsWrongTargetAndExpiredOrRevokedGrant(){
    var now=100L
    val a=ProtectedSessionAuthority{now}
    val g=assertNotNull(a.issue(a.generation(),ProtectedScope.TV_PAIR,"tv:a",true,true,10))
    var calls=0
    assertFalse(a.dispatch(null,ProtectedScope.TV_PAIR,"tv:a"){calls++;true})
    assertFalse(a.dispatch(g,ProtectedScope.TV_POWER,"tv:a"){calls++;true})
    assertFalse(a.dispatch(g,ProtectedScope.TV_PAIR,"tv:b"){calls++;true})
    assertTrue(a.dispatch(g,ProtectedScope.TV_PAIR,"tv:a"){calls++;true})
    now=110
    assertFalse(a.dispatch(g,ProtectedScope.TV_PAIR,"tv:a"){calls++;true})
    a.revokeAll()
    assertFalse(a.dispatch(g,ProtectedScope.TV_PAIR,"tv:a"){calls++;true})
    assertEquals(1,calls)
 }

 @Test fun onlyOneConcurrentOperationCanBeginForAGrant(){
    val a=ProtectedSessionAuthority{100L}
    val g=assertNotNull(a.issue(a.generation(),ProtectedScope.HOME_ASSISTANT_POWER,"target",true,true))
    assertFalse(a.beginOnce(g,ProtectedScope.HOME_ASSISTANT_POWER,"other"))
    val pool=java.util.concurrent.Executors.newFixedThreadPool(8)
    val start=java.util.concurrent.CountDownLatch(1)
    try {
        val attempts=(1..8).map{pool.submit<Boolean>{start.await();a.beginOnce(g,ProtectedScope.HOME_ASSISTANT_POWER,"target")}}
        start.countDown()
        assertEquals(1,attempts.count{it.get(5,java.util.concurrent.TimeUnit.SECONDS)})
        assertTrue(a.allows(g,ProtectedScope.HOME_ASSISTANT_POWER,"target"))
        a.revoke(g)
        assertFalse(a.beginOnce(g,ProtectedScope.HOME_ASSISTANT_POWER,"target"))
    } finally {pool.shutdownNow()}
 }

 @Test fun revokeWaitsForEnqueueAndDeniesSubsequentDispatch(){
    val a=ProtectedSessionAuthority{100}
    val g=assertNotNull(a.issue(a.generation(),ProtectedScope.TV_PAIR,"tv:a",true,true))
    val entered=java.util.concurrent.CountDownLatch(1)
    val release=java.util.concurrent.CountDownLatch(1)
    val revokeStarted=java.util.concurrent.CountDownLatch(1)
    val pool=java.util.concurrent.Executors.newFixedThreadPool(2)
    try{
        val first=pool.submit<Boolean>{a.dispatch(g,ProtectedScope.TV_PAIR,"tv:a"){entered.countDown();release.await();true}}
        assertTrue(entered.await(2,java.util.concurrent.TimeUnit.SECONDS))
        val revoke=pool.submit<Int>{revokeStarted.countDown();a.revokeAll()}
        assertTrue(revokeStarted.await(2,java.util.concurrent.TimeUnit.SECONDS))
        release.countDown()
        assertTrue(first.get(2,java.util.concurrent.TimeUnit.SECONDS))
        revoke.get(2,java.util.concurrent.TimeUnit.SECONDS)
        assertFalse(a.dispatch(g,ProtectedScope.TV_PAIR,"tv:a"){fail("revoked dispatch executed")})
    }finally{release.countDown();pool.shutdownNow()}
 }

 @Test fun revocationCancelsOnlyTheWatchedGrantAndCanBeDetached(){
    var now=100L
    val a=ProtectedSessionAuthority{now}
    val first=assertNotNull(a.issue(a.generation(),ProtectedScope.TV_PAIR,"tv:a",true,true,10))
    var cancellations=0
    assertNull(a.watchRevocation(first,ProtectedScope.TV_PAIR,"tv:b"){cancellations++})
    val watch=assertNotNull(a.watchRevocation(first,ProtectedScope.TV_PAIR,"tv:a"){cancellations++})
    assertNull(a.watchRevocation(first,ProtectedScope.TV_PAIR,"tv:a"){fail("duplicate watch")})
    a.revoke(first)
    a.revoke(first)
    watch.close()
    assertEquals(1,cancellations)
    val second=assertNotNull(a.issue(a.generation(),ProtectedScope.TV_PAIR,"tv:a",true,true,10))
    val detached=assertNotNull(a.watchRevocation(second,ProtectedScope.TV_PAIR,"tv:a"){cancellations++})
    detached.close()
    a.revoke(first)
    a.revokeAll()
    assertEquals(1,cancellations)
    val third=assertNotNull(a.issue(a.generation(),ProtectedScope.TV_PAIR,"tv:a",true,true,10))
    now=110
    assertNull(a.watchRevocation(third,ProtectedScope.TV_PAIR,"tv:a"){fail("expired watch")})
 }

 @Test fun socketInstallationAndRevocationAreOrdered(){
    val a=ProtectedSessionAuthority{100}
    val g=assertNotNull(a.issue(a.generation(),ProtectedScope.TV_PAIR,"tv:a",true,true))
    val entered=java.util.concurrent.CountDownLatch(1)
    val release=java.util.concurrent.CountDownLatch(1)
    val pool=java.util.concurrent.Executors.newFixedThreadPool(2)
    var installed=false
    var cancelled=false
    val watch=assertNotNull(a.watchRevocation(g,ProtectedScope.TV_PAIR,"tv:a"){cancelled=installed})
    try{
        val start=pool.submit<Boolean>{a.dispatch(g,ProtectedScope.TV_PAIR,"tv:a"){
            entered.countDown();release.await();installed=true;true
        }}
        assertTrue(entered.await(2,java.util.concurrent.TimeUnit.SECONDS))
        val stop=pool.submit<Int>{a.revokeAll()}
        release.countDown()
        assertTrue(start.get(2,java.util.concurrent.TimeUnit.SECONDS))
        stop.get(2,java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(cancelled)
        assertFalse(a.dispatch(g,ProtectedScope.TV_PAIR,"tv:a"){fail("revoked socket started")})
    }finally{release.countDown();watch.close();pool.shutdownNow()}
 }

 @Test fun cancellationCannotHoldTheAuthorityLock(){
    val a=ProtectedSessionAuthority{100}
    val g=assertNotNull(a.issue(a.generation(),ProtectedScope.TV_PAIR,"tv:a",true,true))
    val cancelling=java.util.concurrent.CountDownLatch(1)
    val release=java.util.concurrent.CountDownLatch(1)
    val pool=java.util.concurrent.Executors.newFixedThreadPool(2)
    val watch=assertNotNull(a.watchRevocation(g,ProtectedScope.TV_PAIR,"tv:a"){
        cancelling.countDown();release.await()
    })
    try{
        val stop=pool.submit<Int>{a.revokeAll()}
        assertTrue(cancelling.await(2,java.util.concurrent.TimeUnit.SECONDS))
        val decision=pool.submit<Boolean>{a.dispatch(g,ProtectedScope.TV_PAIR,"tv:a"){fail("revoked dispatch")}}
        assertFalse(decision.get(2,java.util.concurrent.TimeUnit.SECONDS))
        val next=pool.submit<ProtectedSessionAuthority.Grant?>{
            a.issue(a.generation(),ProtectedScope.TV_PAIR,"tv:b",true,true)
        }.get(2,java.util.concurrent.TimeUnit.SECONDS)
        assertNotNull(next)
        assertTrue(a.allows(next,ProtectedScope.TV_PAIR,"tv:b"))
        release.countDown()
        stop.get(2,java.util.concurrent.TimeUnit.SECONDS)
    }finally{release.countDown();watch.close();pool.shutdownNow()}
 }

 @Test fun revokingCentralGrantStopsRemainingResidentialActions() {
    val now = 100L
    val wall = java.time.Instant.parse("2026-11-30T15:00:00Z").toEpochMilli()
    val authority = ProtectedSessionAuthority { now }
    val access = ProtectedScope.RESIDENTIAL_SCENE
    val scene = ResidentialScene(
        "Sala", SceneProvider.HA, "https://192.168.1.5",
        listOf(ResidentialStep("light.sala", true), ResidentialStep("light.corredor", true)),
        SceneWindow(0, 1439, "UTC"),
    )
    val target = protectedActionTarget(scene.base, "light.sala", "light.corredor")
    val grant = assertNotNull(authority.issue(authority.generation(), access, target, true, true))
    assertNotEquals(protectedActionTarget("ab", "c"), protectedActionTarget("a", "bc"))
    assertFalse(authority.allows(grant, access, protectedActionTarget(scene.base, "light.corredor")))
    assertFalse(authority.allows(grant, ProtectedScope.VOICE_LIGHT, target))

    val operations = mutableListOf<String>()
    val transport = object : ResidentialPort {
        override fun read(step: ResidentialStep): Boolean {
            operations += "read:${step.resource}"
            return false
        }
        override fun write(step: ResidentialStep): Boolean {
            operations += "write:${step.resource}"
            authority.revokeAll()
            return true
        }
    }
    val result = ResidentialGrant(scene, now).execute(true, true, transport, { now }, { wall }) {
        authority.allows(grant, access, target)
    }
    assertEquals(listOf("read:light.sala", "write:light.sala"), operations)
    assertEquals(HomeResult.REQUESTED_UNCONFIRMED, result.steps.single().result.result)
    assertEquals(1, result.remaining)
 }


 @Test fun tvGrantCannotBeTransferredAcrossDeviceCertificateOrOperation(){
    var now=100L
    val authority=ProtectedSessionAuthority{now}
    val target=protectedActionTarget("SAMSUNG","192.168.1.4","a".repeat(64),"off")
    val grant=assertNotNull(authority.issue(authority.generation(),ProtectedScope.TV_POWER,target,true,true))
    assertTrue(authority.allows(grant,ProtectedScope.TV_POWER,target))
    assertFalse(authority.allows(grant,ProtectedScope.TV_READ,target))
    assertFalse(authority.allows(grant,ProtectedScope.TV_PAIR,target))
    assertFalse(authority.allows(grant,ProtectedScope.TV_POWER,protectedActionTarget("SAMSUNG","192.168.1.5","a".repeat(64),"off")))
    assertFalse(authority.allows(grant,ProtectedScope.TV_POWER,protectedActionTarget("SAMSUNG","192.168.1.4","b".repeat(64),"off")))
    assertFalse(authority.allows(grant,ProtectedScope.TV_POWER,protectedActionTarget("SAMSUNG","192.168.1.4","a".repeat(64),"wake")))
    now+=30_000
    assertFalse(authority.allows(grant,ProtectedScope.TV_POWER,target))
    val next=authority.revokeAll()
    assertNull(authority.issue(next-1,ProtectedScope.TV_POWER,target,true,true))
    assertNull(authority.issue(next,ProtectedScope.TV_POWER,target,false,true))
 }

 @Test fun individualRevocationInvalidatesDelayedIssuanceAndReportsDecision(){
    var now=100L
    val authority=ProtectedSessionAuthority{now}
    val scope=ProtectedScope.HOME_ASSISTANT_POWER
    val target=protectedActionTarget("https://192.168.1.1","light.a","TURN_ON")
    val generation=authority.generation()
    val grant=assertNotNull(authority.issue(generation,scope,target,true,true,10))
    assertEquals(PolicyDecision.NO_GRANT,authority.decision(null,scope,target))
    assertEquals(PolicyDecision.ALLOW,authority.decision(grant,scope,target))
    assertEquals(PolicyDecision.WRONG_SCOPE,authority.decision(grant,ProtectedScope.HOME_ASSISTANT_READ,target))
    assertEquals(PolicyDecision.WRONG_TARGET,authority.decision(grant,scope,"other"))
    now=110
    assertEquals(PolicyDecision.EXPIRED,authority.decision(grant,scope,target))
    authority.revoke(grant)
    assertEquals(PolicyDecision.STALE_CONTEXT,authority.decision(grant,scope,target))
    assertNull(authority.issue(generation,scope,target,true,true))
    assertNotNull(authority.issue(authority.generation(),scope,target,true,true))
 }

 @Test fun profileChangeRevokesCurrentGrantAndCancelsPendingIssuance(){
    val authority=ProtectedSessionAuthority{100L}
    val scope=ProtectedScope.HOME_ASSISTANT_POWER
    val target="light:a"
    val old=authority.generation()
    val grant=assertNotNull(authority.issue(old,scope,target,true,true))
    var cancelled=0
    val watch=assertNotNull(authority.watchRevocation(grant,scope,target){cancelled++})
    val next=authority.bindProfile("profile-a")
    assertNotEquals(old,next)
    assertEquals(1,cancelled)
    assertEquals("profile-a",authority.securityContext().profileId)
    assertFalse(authority.allows(grant,scope,target))
    assertNull(authority.issue(old,scope,target,true,true))
    watch.close()
    authority.revoke(grant)
    assertEquals(1,cancelled)
    assertEquals(next,authority.bindProfile("profile-a"))
    val newer=assertNotNull(authority.issue(next,scope,target,true,true))
    assertTrue(authority.allows(newer,scope,target))
    authority.bindProfile("profile-b")
    assertFalse(authority.allows(newer,scope,target))
    assertNull(authority.issue(next,scope,target,true,true))
    val pending=authority.generation()
    val executor=java.util.concurrent.Executors.newSingleThreadExecutor()
    val waiting=java.util.concurrent.CountDownLatch(1)
    val go=java.util.concurrent.CountDownLatch(1)
    try{
        val task=executor.submit<ProtectedSessionAuthority.Grant?>{waiting.countDown();go.await();authority.issue(pending,scope,target,true,true)}
        assertTrue(waiting.await(2,java.util.concurrent.TimeUnit.SECONDS))
        authority.bindProfile(null)
        go.countDown()
        assertNull(task.get(2,java.util.concurrent.TimeUnit.SECONDS))
    }finally{go.countDown();executor.shutdownNow()}
 }

 @Test fun localRevocationObservesOnlyTheOriginalContext() {
    val authority = ProtectedSessionAuthority { 100L }
    authority.bindProfile("first")
    val first = authority.securityContext()
    var cancellations = 0
    assertNull(authority.watchLocalRevocation(null) { fail("Absent context registered") })
    assertNull(authority.watchLocalRevocation(first.copy(schemaVersion = 0)) { fail("Old schema registered") })
    var detachedCalls = 0
    val detached = assertNotNull(authority.watchLocalRevocation(first) { detachedCalls++ })
    detached.close()
    val watch = assertNotNull(authority.watchLocalRevocation(first) {
        assertEquals(PolicyDecision.STALE_CONTEXT, authority.decisionForLocalContext(first))
        cancellations++
    })
    authority.bindProfile("first")
    assertEquals(0, cancellations)
    authority.bindProfile("second")
    assertEquals(1, cancellations)
    assertEquals(0, detachedCalls)
    assertNull(authority.watchLocalRevocation(first) { fail("Stale context registered") })
    val second = authority.securityContext()
    assertNotNull(authority.watchLocalRevocation(second) { cancellations++ })
    watch.close()
    authority.revokeAll()
    authority.revokeAll()
    assertEquals(2, cancellations)
 }

 @Test fun singleGrantRevocationInvalidatesLocalWatchWithoutHoldingAuthorityMonitor() {
    val authority = ProtectedSessionAuthority { 100L }
    val scope = ProtectedScope.VOICE_LIGHT
    val grant = assertNotNull(authority.issue(authority.generation(), scope, "light:a", true, true))
    val completed = mutableListOf<String>()
    assertNotNull(authority.watchLocalRevocation(authority.securityContext()) {
        assertFalse(Thread.holdsLock(authority))
        completed += "local"
    })
    assertNotNull(authority.watchRevocation(grant, scope, "light:a") { completed += "transport" })
    authority.revoke(grant)
    assertEquals(listOf("local", "transport"), completed)
 }

 @Test fun acousticUpdateRequiresAnAttachedWatchFromTheSameAuthority() {
    val authority = ProtectedSessionAuthority { 100L }
    val other = ProtectedSessionAuthority { 100L }
    val context = authority.securityContext()
    var cancelled = 0
    val watch = assertNotNull(authority.watchAcousticRevocation(context) { cancelled++ })
    assertEquals("committed", authority.localAcousticUpdate(context, watch) { "committed" })
    assertNull(other.localAcousticUpdate(context, watch) { fail("Foreign watch admitted") })
    watch.close()
    watch.close()
    assertNull(authority.localAcousticUpdate(context, watch) { fail("Closed watch admitted") })
    authority.revokeAll()
    assertEquals(0, cancelled)
 }
}
