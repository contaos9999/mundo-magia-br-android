package br.com.mundomagia.app

import android.content.Context as AndroidContext
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class Phase02CentralContractTest {
    @Test fun m32ConsumesVersionedSecurityContextFromM33WithRealPinAndFailClosedDispatch(){
        val context=ApplicationProvider.getApplicationContext<AndroidContext>()
        val ns="phase02-contract-"+UUID.randomUUID()
        val vault=ParentPinVault(context,ns)
        val a=ProtectedSessionAuthority{100L}
        try{
            assertTrue(vault.enroll("815703".toCharArray(),"815703".toCharArray()))
            a.bindProfile("child-fixture")
            val scope=ProtectedScope.RESIDENTIAL_DIAGNOSTIC
            val target=protectedActionTarget("fixture","switch.plug","READ")
            assertNull(a.issue(a.generation(),scope,target,vault.verify("815704".toCharArray()),true))
            val g=checkNotNull(a.issue(a.generation(),scope,target,vault.verify("815703".toCharArray()),true))
            val live=a.securityContext()
            var calls=0
            for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),
                live.copy(generation=-1),live.copy(profileId=""),live.copy(profileId="other"))){
                assertFalse(a.dispatchForContext(g,scope,target,bad){calls++;true})
                assertNull(a.watchForContext(g,scope,target,bad){fail("Rejected context registered")})
            }
            assertEquals(0,calls)
            assertEquals(PolicyDecision.NO_GRANT,a.decisionForContext(null,scope,target,live))
            assertFalse(a.dispatchForContext(g,ProtectedScope.TV_POWER,target,live){calls++;true})
            assertFalse(a.dispatchForContext(g,scope,"other",live){calls++;true})
            var cancelled=0
            val watch=checkNotNull(a.watchForContext(g,scope,target,live){cancelled++})
            assertTrue(a.dispatchForContext(g,scope,target,live){calls++;true})
            assertEquals(1,calls)
            a.bindProfile("other")
            assertEquals(1,cancelled)
            assertFalse(a.dispatchForContext(g,scope,target,live){calls++;true})
            assertEquals(1,calls)
            watch.close()
        }finally{
            a.revokeAll();context.deleteSharedPreferences(ns)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$ns")}
        }
    }

    @Test fun bleAndCasterRejectStaleOrUnavailableContextBeforeAccessingTransport(){
        val context=ApplicationProvider.getApplicationContext<AndroidContext>()
        val a=ProtectedSessionAuthority{1000L}
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync{
            val lab=BleLab(context,a)
            val live=a.securityContext()
            try{
                for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
                    lab.scanAuthorized(bad)
                    assertFalse(lab.scanning);assertTrue(lab.devices.isEmpty())
                    assertEquals("Contexto Bluetooth indisponível",lab.state)
                    assertFalse(lab.caster.grant(lab.caster.connectionToken,true,bad))
                }
                a.revokeAll()
                lab.scanAuthorized(live)
                assertFalse(lab.scanning);assertTrue(lab.devices.isEmpty())
                assertFalse(lab.caster.grant(lab.caster.connectionToken,true,live))
                assertFalse(lab.caster.authorized)
            }finally{lab.disconnect()}
        }
    }

    @Test fun bleConnectionCleanupNeverRebindsASelectionToNewProfileOrGeneration(){
        val context=ApplicationProvider.getApplicationContext<AndroidContext>()
        val a=ProtectedSessionAuthority{1000L}
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync{
            val lab=BleLab(context,a)
            try{
                a.bindProfile("first")
                val selected=a.securityContext()
                assertTrue(lab.resetLinkForConnection(selected))
                a.bindProfile("second")
                assertFalse(lab.resetLinkForConnection(selected))
                assertEquals("Seleção Bluetooth expirada; busque novamente.",lab.state)
                assertFalse(lab.connecting)
                assertFalse(lab.canReconnect)
                assertFalse(lab.caster.authorized)
                val current=a.securityContext()
                assertTrue(lab.resetLinkForConnection(current))
                a.revokeAll()
                assertFalse(lab.resetLinkForConnection(current))
                assertFalse(lab.resetLinkForConnection(null))
                assertFalse(lab.connecting)
                assertTrue(lab.devices.isEmpty())
            }finally{lab.disconnect()}
        }
    }

    @Test fun castSelectionCannotAuthorizeFramesAndReceiverReplacementIsDenied(){
        val a=ProtectedSessionAuthority{1000L}
        val app="fixture-app"
        val selected="fixture-device"
        val selection=checkNotNull(a.issue(a.generation(),ProtectedScope.CAST_DISPLAY,protectedActionTarget("cast-selection",app),true,true))
        val before=CastDisplayGate(a,selection,a.securityContext(),app,selected)
        assertFalse(before.dispatch(selected){fail("Selection grant sent a frame");true})
        a.revoke(selection)
        val g=checkNotNull(a.issue(a.generation(),ProtectedScope.CAST_DISPLAY,castDeviceTarget(app,selected),true,true))
        val live=a.securityContext()
        for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
            assertFalse(CastDisplayGate(a,g,bad,app,selected).dispatch(selected){fail("Invalid context sent a frame");true})
        }
        val gate=CastDisplayGate(a,g,live,app,selected)
        var sends=0
        assertFalse(gate.dispatch("different"){sends++;true})
        assertFalse(gate.dispatch(null){sends++;true})
        assertTrue(gate.dispatch(selected){sends++;true})
        a.revoke(g)
        assertFalse(gate.dispatch(selected){sends++;true})
        assertEquals(1,sends)
    }

    @Test fun androidCastEmitsOnlyAuthorizedFramesForWebReceiver() {
        val authority = ProtectedSessionAuthority { 1000L }
        val app = "virtual-cast-app"
        val device = "virtual-cast-receiver"
        val session = "33dd77a0-24ba-4119-9fc1-3994bf9d916c"
        val scope = ProtectedScope.CAST_DISPLAY
        val target = castDeviceTarget(app, device)
        val live = authority.securityContext()
        val grant = checkNotNull(authority.issue(live.generation, scope, target, true, true))
        val gate = CastDisplayGate(authority, grant, live, app, device)
        val payloads = mutableListOf<String>()
        val send: (String) -> Boolean = { payload -> payloads.add(payload); true }
        val opening = TvFrame(100, 100, 0, 0)
        val update = TvFrame(70, 0, 2, 1)
        try {
            assertFalse(gate.dispatchFrame("other", session, 0, opening, send))
            assertTrue(gate.dispatchFrame(device, session, 0, opening, send))
            assertTrue(gate.dispatchFrame(device, session, 1, update, send))
            authority.revoke(grant)
            assertFalse(gate.dispatchFrame(device, session, 2, update, send))
            assertEquals(2, payloads.size)
            for (payload in payloads) android.util.Log.i("MMBCastProof", payload)
        } finally {
            authority.revokeAll()
        }
    }

    @Test fun externalPresentationConsumesOriginalContextAndSingleUseGrant(){
        val a=ProtectedSessionAuthority{1000L}
        a.bindProfile("display-fixture")
        val live=a.securityContext()
        val id=17
        val target=protectedActionTarget("external-display",id.toString())
        val grant=checkNotNull(a.issue(a.generation(),ProtectedScope.TV_EXTERNAL_DISPLAY,target,true,true))
        var opens=0
        var frames=0
        for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
            val rejected=ExternalDisplayPolicyGate(a,grant,bad,id)
            assertFalse(rejected.open(id,true){opens++;true})
            assertFalse(rejected.update(id,true){frames++;true})
        }
        val gate=ExternalDisplayPolicyGate(a,grant,live,id)
        assertFalse(gate.open(null,true){opens++;true})
        assertFalse(gate.open(id+1,true){opens++;true})
        assertFalse(gate.open(id,false){opens++;true})
        assertFalse(gate.update(id,true){frames++;true})
        assertTrue(gate.open(id,true){opens++;true})
        assertFalse(gate.open(id,true){opens++;true})
        assertFalse(ExternalDisplayPolicyGate(a,grant,live,id).open(id,true){opens++;true})
        assertTrue(gate.update(id,true){frames++;true})
        assertFalse(gate.update(id+1,true){frames++;true})
        assertFalse(gate.update(id,false){frames++;true})
        a.revoke(grant)
        assertFalse(gate.update(id,true){frames++;true})
        assertEquals(1,opens)
        assertEquals(1,frames)
    }

    @Test fun tvLanTransportsRejectWrongScopeTargetAndRevokedGrantBeforeStarting(){
        val a=ProtectedSessionAuthority{100L}
        val address="192.168.123.17"
        val target=protectedActionTarget("tv-lan-send",address)
        val wrong=checkNotNull(a.issue(a.generation(),ProtectedScope.CASTER_LAB,target,true,true))
        val statuses=mutableListOf<String>()
        val network=object:TvNetworkGate{
            override fun active()=true
            override fun accepts(peer:java.net.InetAddress)=false
            override fun bind(socket:java.net.Socket){fail("Rejected socket")}
        }
        val sender=TvLanSender(address,a,wrong,a.securityContext(),network){statuses.add(it)}
        sender.start()
        assertEquals(listOf("Sessão encerrada: autorização central recusada."),statuses)
        assertTrue(sender.key.all{it==0.toByte()})
        assertTrue(a.allows(wrong,ProtectedScope.CASTER_LAB,target))
        a.revokeAll()
        val valid=checkNotNull(a.issue(a.generation(),ProtectedScope.TV_LAN_DISPLAY,target,true,true))
        val receiveKey=ByteArray(16){7}
        val receiver=TvLanReceiver(address,receiveKey,a,valid,a.securityContext(),network,{fail("Unauthorized frame")},{statuses.add(it)})
        receiver.start()
        assertTrue(receiveKey.all{it==0.toByte()})
        assertEquals("Sessão encerrada: autorização central recusada.",statuses.last())
        assertTrue(a.allows(valid,ProtectedScope.TV_LAN_DISPLAY,target))
        a.revokeAll()
        val own=checkNotNull(a.issue(a.generation(),ProtectedScope.TV_LAN_DISPLAY,target,true,true))
        a.revokeAll()
        TvLanSender(address,a,own,a.securityContext(),network){statuses.add(it)}.start()
        assertEquals(3,statuses.size)
        val live=checkNotNull(a.issue(a.generation(),ProtectedScope.TV_LAN_DISPLAY,target,true,true))
        val ctx=a.securityContext()
        for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(schemaVersion=2),ctx.copy(generation=-1),ctx.copy(profileId="other"))){
            val rejected=TvLanSender(address,a,live,bad,network){statuses.add(it)}
            rejected.start()
            assertTrue(rejected.key.all{it==0.toByte()})
            assertEquals("Sessão encerrada: autorização central recusada.",statuses.last())
            assertTrue(a.allows(live,ProtectedScope.TV_LAN_DISPLAY,target))
        }
        TvLanSender(address,a,null,ctx,network){statuses.add(it)}.start()
        assertEquals(9,statuses.size)
        a.revokeAll()
    }

    @Test fun m08DuelConsumesCentralPolicyWithValidInvalidAbsentAndOldContext(){
        val a=ProtectedSessionAuthority{100L}
        a.bindProfile("player-a")
        val ctx=a.securityContext()
        for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(schemaVersion=2),ctx.copy(generation=-1),ctx.copy(profileId="player-b"))){
            assertNull(VirtualDuel.authorized("m","player-a","player-b",100,a,bad))
        }
        val g=checkNotNull(VirtualDuel.authorized("m","player-a","player-b",100,a,ctx))
        val event=DuelEvent("one","m","player-a",0,DuelMove.ATTACK,Source.SIMULATED,Context.GAME,100)
        val initial=g.state
        for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(schemaVersion=2),ctx.copy(generation=-1),ctx.copy(profileId="player-b"))){
            assertFalse(g.playAuthorized(event,101,a,bad))
            assertEquals(initial,g.state)
        }
        assertFalse(g.play(event,101))
        assertFalse(g.playAuthorized(event.copy(source=Source.REAL),101,a,ctx))
        assertEquals(initial,g.state)
        assertEquals(PolicyDecision.LOCAL_ONLY,a.decisionForLocalContext(ctx))
        assertFalse(a.dispatch(null,ProtectedScope.TV_POWER,"tv"){fail("Local game cannot dispatch physical effect");true})
        assertTrue(g.playAuthorized(event,101,a,ctx))
        assertEquals(80,g.state.second.life)
        val before=g.state
        a.revokeAll()
        val next=event.copy(eventId="two",playerId="player-b",turn=1)
        assertFalse(g.playAuthorized(next,101,a,ctx))
        assertFalse(g.playAuthorized(next,101,a,a.securityContext()))
        assertEquals(before,g.state)
    }

    @Test fun m11VirtualSceneConsumesPolicyDecisionWithValidInvalidAbsentAndOldContext(){
        val a=ProtectedSessionAuthority{100L}
        a.bindProfile("child-fixture")
        val ctx=a.securityContext()
        val engine=VirtualSceneEngine()
        val scene=VirtualScene("Fixture",listOf(VirtualAction(VirtualOperation.LIGHT_POWER,1)))
        val session=PreviewSession("session","child-fixture",100,10000)
        fun event(id:String,source:Source=Source.SIMULATED)=PreviewInvocation(id,session.sessionId,session.profileId,source,Context.LAB,101)
        val initial=engine.snapshot()
        for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(schemaVersion=2),ctx.copy(generation=-1),ctx.copy(profileId="other"))){
            assertFalse(engine.openAuthorized(session,a,bad))
            assertTrue(engine.runAuthorized(scene,event("bad"),101,0,a,bad).results.isEmpty())
            assertEquals(initial,engine.snapshot())
        }
        assertEquals(PolicyDecision.LOCAL_ONLY,a.decisionForLocalContext(ctx))
        assertFalse(a.allows(null,ProtectedScope.TV_POWER,"fixture"))
        assertTrue(engine.openAuthorized(session,a,ctx))
        for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(schemaVersion=2),ctx.copy(generation=-1),ctx.copy(profileId="other"))){
            assertTrue(engine.runAuthorized(scene,event("running-bad"),101,0,a,bad).results.isEmpty())
            assertFalse(engine.restoreAuthorized(101,a,bad))
            assertEquals(initial,engine.snapshot())
        }
        val foreign=ProtectedSessionAuthority{100L}
        foreign.bindProfile("child-fixture")
        assertEquals(ctx,foreign.securityContext())
        assertTrue(engine.runAuthorized(scene,event("foreign"),101,0,foreign,foreign.securityContext()).results.isEmpty())
        assertTrue(engine.runAuthorized(scene,event("real",Source.REAL),101,0,a,ctx).results.isEmpty())
        assertEquals(initial,engine.snapshot())
        assertEquals(PreviewOutcome.SIMULATED_APPLIED,
            engine.runAuthorized(scene,event("good"),101,0,a,ctx).results.single().outcome)
        assertEquals(1,engine.snapshot()[VirtualOperation.LIGHT_POWER])
        val changed=engine.snapshot()
        a.revokeAll()
        assertTrue(engine.runAuthorized(scene,event("after"),101,0,a,ctx).results.isEmpty())
        assertFalse(engine.restoreAuthorized(101,a,ctx))
        val refreshed=a.securityContext()
        assertTrue(engine.runAuthorized(scene,event("refreshed"),101,0,a,refreshed).results.isEmpty())
        assertFalse(engine.restoreAuthorized(101,a,refreshed))
        assertEquals(changed,engine.snapshot())
    }
}
