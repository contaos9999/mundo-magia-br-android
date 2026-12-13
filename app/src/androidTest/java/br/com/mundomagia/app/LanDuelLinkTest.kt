package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LanDuelLinkTest{
    @Test fun linkedWandGesturesAreAttributedToTheirTlsPeersAndTurn(){
        class Participant(profile:String){
            var clock=1_000L
            val authority=ProtectedSessionAuthority{clock}.apply{bindProfile(profile)}
            val context=authority.securityContext()
            val target=protectedActionTarget("lan-duel",profile)
            val parent=checkNotNull(authority.issue(context.generation,ProtectedScope.LAN_DUEL,target,true,true))
            val casterTarget=protectedActionTarget("caster",profile)
            val caster=checkNotNull(authority.issueDuelCaster(parent,casterTarget,context,true))
            val link=PhysicalLinkFence(authority).apply{check(bind(caster))}
            val calibration=PhysicalImuCalibration(listOf(0.0,0.0,0.0),listOf(0.0,0.0,1000.0),10.0)

            fun protego():PhysicalGestureIntent{
                val session=checkNotNull(GestureSpellSession.physicalOfficial(authority,context,clock,.85,
                    caster,casterTarget,1,"local-wand",1))
                val capture=IndexedImuCapture()
                List(36){i->ImuSample((i-4).coerceAtLeast(0)*100,0,0,0,0,1000)}.chunked(12)
                    .forEachIndexed{index,samples->capture.append(CasterReport.Imu(index*12,samples),true,clock+50+index*120)}
                val feature=checkNotNull(capture.finishTimed(calibration))
                val model=PhysicalTemplateModel(1,LabGesture.entries.associateWith{
                    if(it==LabGesture.CIRCLE)feature.feature else ImuFeature(List(96){-.9})
                },calibration)
                clock+=500
                assertEquals(LabGesture.CIRCLE,session.imu(feature,model,clock))
                return checkNotNull(session.finishPhysical(clock)).also{assertEquals("protego",it.spellId)}
            }

            fun submit(transport:LanDuelLink,intent:PhysicalGestureIntent,turn:Int)=
                authority.submitDuelGesture(parent,intent){move,live->transport.submitPhysical(move,turn,live)}

            fun gate()=LanDuelSecurity(authority,parent,checkNotNull(context.profileId),target,context){true}
        }
        val first=Participant("first")
        val second=Participant("second")
        val invites=LinkedBlockingQueue<String>()
        val hostStates=LinkedBlockingQueue<DuelState>()
        val guestStates=LinkedBlockingQueue<DuelState>()
        val host=LanDuelLink(0,first.gate(),{hostStates.offer(it)},{})
        val guest=LanDuelLink(1,second.gate(),{guestStates.offer(it)},{})
        fun state():DuelState{
            val received=checkNotNull(hostStates.poll(12,TimeUnit.SECONDS))
            assertEquals(received,guestStates.poll(12,TimeUnit.SECONDS))
            return received
        }
        try{
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            guest.guest(checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(12,TimeUnit.SECONDS)),true))){}
            assertEquals(0,state().turn)
            val hostGesture=first.protego()
            assertFalse(second.submit(guest,hostGesture,0))
            assertFalse(second.submit(guest,second.protego(),0))
            assertTrue(first.submit(host,hostGesture,0))
            assertFalse(first.submit(host,hostGesture,0))
            val moved=state()
            assertTrue(moved.first.shield)
            assertFalse(moved.second.shield)
            first.link.lose()
            assertTrue(second.submit(guest,second.protego(),1))
            val defended=state()
            assertEquals(2,defended.turn)
            assertTrue(defended.second.shield)
        }finally{host.stop();guest.stop();first.authority.revokeAll();second.authority.revokeAll()}
    }

    @Test fun twoRealTlsPeersAgreeWithEngineAndRejectWrongTurns(){
        val invites=LinkedBlockingQueue<String>()
        val first=LinkedBlockingQueue<DuelState>();val second=LinkedBlockingQueue<DuelState>()
        val hostCues=LinkedBlockingQueue<Pair<DuelState,DuelMove?>>()
        val guestCues=LinkedBlockingQueue<Pair<DuelState,DuelMove?>>()
        val hostEnd=LinkedBlockingQueue<DuelState>();val guestEnd=LinkedBlockingQueue<DuelState>()
        val host=LanDuelLink(0,{true},{first.offer(it)},{},
            onPresentation={state,move->hostCues.offer(state to move);error("Optional renderer failure")},
            onFinalPresentation={hostEnd.offer(it)})
        val guest=LanDuelLink(1,{true},{second.offer(it)},{},
            onPresentation={state,move->guestCues.offer(state to move)},
            onFinalPresentation={guestEnd.offer(it)})
        try{
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            val code=checkNotNull(invites.poll(12,TimeUnit.SECONDS))
            assertNull(LanDuelInvite.parse(code))
            val invite=checkNotNull(LanDuelInvite.parse(code,true))
            guest.guest(invite){}
            var a=checkNotNull(first.poll(12,TimeUnit.SECONDS));var b=checkNotNull(second.poll(12,TimeUnit.SECONDS))
            assertEquals(a,b)
            assertEquals(a to null,hostCues.poll(12,TimeUnit.SECONDS))
            assertEquals(b to null,guestCues.poll(12,TimeUnit.SECONDS))
            assertTrue(hostEnd.isEmpty());assertTrue(guestEnd.isEmpty())
            while(a.outcome==null){
                val current=if(a.turn%2==0)host else guest
                val other=if(a.turn%2==0)guest else host
                assertFalse(other.submit(DuelMove.ATTACK))
                assertTrue(current.submit(DuelMove.ATTACK))
                a=checkNotNull(first.poll(12,TimeUnit.SECONDS));b=checkNotNull(second.poll(12,TimeUnit.SECONDS))
                assertEquals(a,b)
                assertEquals(a to DuelMove.ATTACK,hostCues.poll(12,TimeUnit.SECONDS))
                assertEquals(b to DuelMove.ATTACK,guestCues.poll(12,TimeUnit.SECONDS))
                if(a.outcome==null){assertTrue(hostEnd.isEmpty());assertTrue(guestEnd.isEmpty())}
            }
            assertEquals(DuelOutcome.FIRST_WINS,a.outcome)
            assertEquals(a,hostEnd.poll(12,TimeUnit.SECONDS));assertEquals(b,guestEnd.poll(12,TimeUnit.SECONDS))
            assertTrue(hostCues.isEmpty());assertTrue(guestCues.isEmpty())
            assertFalse(host.submit(DuelMove.ATTACK));assertFalse(guest.submit(DuelMove.ATTACK))
        }finally{host.stop();guest.stop()}
    }
    @Test fun m22LanPolicyControlsRealListenerAndRevokesIt(){
        val a=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        a.bindProfile("a")
        val target=protectedActionTarget("lan-duel","a","true","127.0.0.1","","")
        val wrong=checkNotNull(a.issue(a.generation(),ProtectedScope.TV_POWER,target,true,true))
        fun rejected(grant:ProtectedSessionAuthority.Grant?,bound:String,ctx:SecurityContext?){
            val status=LinkedBlockingQueue<String>();val invites=LinkedBlockingQueue<String>()
            val link=LanDuelLink(0,LanDuelSecurity(a,grant,"a",bound,ctx){true},{fail("Denied state")},{status.offer(it)})
            try{
                link.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
                awaitClosed(status)
                assertNull(invites.poll(100,TimeUnit.MILLISECONDS))
                assertFalse(link.submit(DuelMove.ATTACK))
            }finally{link.stop()}
        }
        rejected(wrong,target,a.securityContext())
        rejected(null,target,a.securityContext())
        a.revoke(wrong)
        val g=checkNotNull(a.issue(a.generation(),ProtectedScope.LAN_DUEL,target,true,true))
        val ctx=a.securityContext()
        rejected(g,"wrong-target",ctx)
        for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(schemaVersion=2),ctx.copy(generation=-1),ctx.copy(profileId="b")))rejected(g,target,bad)
        val invites=LinkedBlockingQueue<String>();val status=LinkedBlockingQueue<String>()
        val live=LanDuelLink(0,LanDuelSecurity(a,g,"a",target,ctx){true},{fail("No guest")},{status.offer(it)})
        try{
            live.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            val invite=checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(12,TimeUnit.SECONDS)),true))
            try{
                a.revoke(g);awaitClosed(status);assertListenerClosed(invite.port)
                assertFalse(live.submit(DuelMove.ATTACK))
            }finally{invite.secret.fill(0)}
            rejected(g,target,ctx)
        }finally{live.stop();a.revokeAll()}
    }

    @Test fun m22LanSecurityContextControlsTwoActualTlsPeers(){
        val a=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        val b=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        a.bindProfile("a");b.bindProfile("b")
        val at="host";val bt="guest"
        val ga=checkNotNull(a.issue(a.generation(),ProtectedScope.LAN_DUEL,at,true,true))
        val gb=checkNotNull(b.issue(b.generation(),ProtectedScope.LAN_DUEL,bt,true,true))
        val ac=a.securityContext();val bc=b.securityContext()
        for(bad in listOf(null,bc.copy(schemaVersion=0),bc.copy(schemaVersion=2),bc.copy(generation=-1),bc.copy(profileId="a"))){
            val gate=LanDuelSecurity(b,gb,"b",bt,bad){true}
            assertFalse(gate.allowed())
            val status=LinkedBlockingQueue<String>()
            val denied=LanDuelLink(0,gate,{fail("Denied state")},{status.offer(it)})
            try{
                denied.host("127.0.0.1",0,{it.isLoopbackAddress},{fail("Denied invite")})
                awaitClosed(status);assertFalse(denied.submit(DuelMove.ATTACK))
            }finally{denied.stop()}
        }
        val invites=LinkedBlockingQueue<String>();val one=LinkedBlockingQueue<DuelState>();val two=LinkedBlockingQueue<DuelState>()
        val guestStatus=LinkedBlockingQueue<String>()
        val host=LanDuelLink(0,LanDuelSecurity(a,ga,"a",at,ac){true},{one.offer(it)},{})
        val guest=LanDuelLink(1,LanDuelSecurity(b,gb,"b",bt,bc){true},{two.offer(it)},{guestStatus.offer(it)})
        try{
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            guest.guest(checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(12,TimeUnit.SECONDS)),true))){}
            assertEquals(checkNotNull(one.poll(12,TimeUnit.SECONDS)),checkNotNull(two.poll(12,TimeUnit.SECONDS)))
            assertTrue(host.submit(DuelMove.ATTACK))
            val moved=checkNotNull(one.poll(12,TimeUnit.SECONDS))
            assertEquals(moved,checkNotNull(two.poll(12,TimeUnit.SECONDS)))
            assertEquals(1,moved.turn)
            b.bindProfile("other")
            awaitClosed(guestStatus)
            assertFalse(guest.submit(DuelMove.ATTACK))
            assertFalse(LanDuelSecurity(b,gb,"b",bt,bc){true}.allowed())
        }finally{host.stop();guest.stop();a.revokeAll();b.revokeAll()}
    }

    @Test fun wrongInvitationNeverReceivesGameState(){
        val invites=LinkedBlockingQueue<String>();val states=LinkedBlockingQueue<DuelState>()
        val host=LanDuelLink(0,{true},{states.offer(it)},{})
        val guest=LanDuelLink(1,{true},{states.offer(it)},{})
        try{
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            val invite=checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(12,TimeUnit.SECONDS)),true))
            invite.secret[0]=(invite.secret[0].toInt() xor 1).toByte()
            guest.guest(invite){}
            assertNull(states.poll(4,TimeUnit.SECONDS))
            assertFalse(guest.submit(DuelMove.ATTACK));assertFalse(host.submit(DuelMove.ATTACK))
        }finally{host.stop();guest.stop()}
    }

    @Test fun networkLossClosesListenerWithoutAnyUiPolling(){
        val active=java.util.concurrent.atomic.AtomicBoolean(true)
        val invites=LinkedBlockingQueue<String>()
        val statuses=LinkedBlockingQueue<String>()
        val states=LinkedBlockingQueue<DuelState>()
        val host=LanDuelLink(0,{active.get()},{states.offer(it)},{statuses.offer(it)})
        try{
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            val invite=checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(12,TimeUnit.SECONDS)),true))
            try{
                active.set(false)
                assertTrue(awaitClosed(statuses).contains("rede Wi-Fi"))
                assertListenerClosed(invite.port)
                assertNull(states.poll(300,TimeUnit.MILLISECONDS))
                assertFalse(host.submit(DuelMove.ATTACK))
            }finally{invite.secret.fill(0)}
        }finally{host.stop()}
    }

    @Test fun concurrentStopAndNetworkLossCloseListenerBeforeReturning(){
        repeat(3){
            val active=java.util.concurrent.atomic.AtomicBoolean(true)
            val invites=LinkedBlockingQueue<String>()
            val host=LanDuelLink(0,{active.get()},{},{})
            val pool=java.util.concurrent.Executors.newFixedThreadPool(2)
            try{
                host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
                val invite=checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(12,TimeUnit.SECONDS)),true))
                try{
                    val start=java.util.concurrent.CountDownLatch(1)
                    val first=pool.submit{start.await();active.set(false);host.stop()}
                    val second=pool.submit{start.await();host.stop()}
                    start.countDown()
                    first.get(5,TimeUnit.SECONDS);second.get(5,TimeUnit.SECONDS)
                    assertListenerClosed(invite.port)
                    assertFalse(host.submit(DuelMove.ATTACK))
                }finally{invite.secret.fill(0)}
            }finally{host.stop();pool.shutdownNow()}
        }
    }

    @Test fun unauthenticatedSocketCannotKeepHandshakeOpenPastDeadline(){
        val invites=LinkedBlockingQueue<String>()
        val statuses=LinkedBlockingQueue<String>()
        val states=LinkedBlockingQueue<DuelState>()
        val host=LanDuelLink(0,{true},{states.offer(it)},{statuses.offer(it)},LanDuelLimits(handshakeMs=500))
        try{
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            val invite=checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(12,TimeUnit.SECONDS)),true))
            try{
                java.net.Socket("127.0.0.1",invite.port).use{
                    awaitClosed(statuses)
                    assertNull(states.poll(300,TimeUnit.MILLISECONDS))
                    assertFalse(host.submit(DuelMove.ATTACK))
                    assertListenerClosed(invite.port)
                }
            }finally{invite.secret.fill(0)}
        }finally{host.stop()}
    }

    private fun awaitClosed(statuses:LinkedBlockingQueue<String>):String{
        val deadline=android.os.SystemClock.elapsedRealtime()+5000
        while(android.os.SystemClock.elapsedRealtime()<deadline){
            val message=statuses.poll(100,TimeUnit.MILLISECONDS)?:continue
            if(message.startsWith("Partida encerrada"))return message
        }
        error("transport did not close")
    }

    private fun assertListenerClosed(port:Int){
        assertTrue(runCatching{
            java.net.Socket().use{it.connect(java.net.InetSocketAddress("127.0.0.1",port),500)}
        }.isFailure)
    }

    @Test fun rankedTlsPeersPersistTheSameConfirmedMatchAcrossVaultReopen(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val a=java.util.UUID.randomUUID().toString();val b=java.util.UUID.randomUUID().toString()
        val va=LanRankingVault(context,a);val vb=LanRankingVault(context,b)
        val invites=LinkedBlockingQueue<String>();val first=LinkedBlockingQueue<DuelState>();val second=LinkedBlockingQueue<DuelState>()
        val firstStatus=LinkedBlockingQueue<String>();val secondStatus=LinkedBlockingQueue<String>()
        val host=LanDuelLink(0,{true},{first.offer(it)},{firstStatus.offer(it)},rank=va)
        val guest=LanDuelLink(1,{true},{second.offer(it)},{secondStatus.offer(it)},rank=vb)
        try{
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            guest.guest(checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(15,TimeUnit.SECONDS)),true))){}
            var one=checkNotNull(first.poll(20,TimeUnit.SECONDS));var two=checkNotNull(second.poll(20,TimeUnit.SECONDS))
            assertEquals(one,two)
            while(one.outcome==null){
                assertTrue((if(one.turn%2==0)host else guest).submit(DuelMove.ATTACK))
                one=checkNotNull(first.poll(15,TimeUnit.SECONDS));two=checkNotNull(second.poll(15,TimeUnit.SECONDS));assertEquals(one,two)
            }
            assertEquals(DuelOutcome.FIRST_WINS,one.outcome)
            fun confirmed(queue:LinkedBlockingQueue<String>){
                val deadline=android.os.SystemClock.elapsedRealtime()+20000
                while(android.os.SystemClock.elapsedRealtime()<deadline){
                    val status=queue.poll(100,TimeUnit.MILLISECONDS)?:continue
                    if(status.startsWith("Duelo concluído")){assertTrue(status.contains("salvo neste perfil"));return}
                    assertFalse(status.startsWith("Partida encerrada"))
                }
                fail("Ranking não confirmado")
            }
            confirmed(firstStatus);confirmed(secondStatus)
            val oneScore=LanRankingVault(context,a).standings().single()
            val twoScore=LanRankingVault(context,b).standings().single()
            assertEquals(1,oneScore.matches);assertEquals(3,oneScore.points);assertEquals(0,oneScore.peerPoints)
            assertEquals(1,twoScore.matches);assertEquals(0,twoScore.points);assertEquals(3,twoScore.peerPoints)
            assertEquals(LanMatchProof.fingerprint(vb.publicKey()),oneScore.peer)
            val raw=context.getSharedPreferences("lan_rank_"+a,android.content.Context.MODE_PRIVATE).getStringSet("receipts",emptySet())!!.single()
            val receipt=checkNotNull(LanMatchProof.parse(raw))
            assertTrue(va.record(receipt){true})
            assertFalse(va.record(receipt.copy(guestNonce=java.util.UUID.randomUUID().toString())){true})
            assertFalse(va.record(receipt){false})
            assertEquals(oneScore,LanRankingVault(context,a).standings().single())
        }finally{
            host.stop();guest.stop()
            for(id in listOf(a,b)){
                context.deleteSharedPreferences("lan_rank_"+id)
                java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.lan.rank."+id)}
            }
        }
    }

    @Test fun rankedPeersReconcileSignedHistoryOnlyAfterFreshKeyProof(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val ids=List(3){java.util.UUID.randomUUID().toString()}
        val a=LanRankingVault(context,ids[0]);val b=LanRankingVault(context,ids[1]);val unrelated=LanRankingVault(context,ids[2])
        val ka=a.publicKey();val kb=b.publicKey();val kc=unrelated.publicKey()
        fun completed(first:String,second:String,one:LanRankingVault,two:LanRankingVault):LanMatchProof{
            val raw=LanMatchProof(java.util.UUID.randomUUID().toString(),java.util.UUID.randomUUID().toString(),
                first,second,List(9){DuelMove.ATTACK},"","")
            return raw.copy(firstSignature=one.sign(raw){true},secondSignature=two.sign(raw){true})
        }
        val shared=completed(ka,kb,a,b);val private=completed(ka,kc,a,unrelated)
        val invites=LinkedBlockingQueue<String>();val first=LinkedBlockingQueue<DuelState>();val second=LinkedBlockingQueue<DuelState>()
        val host=LanDuelLink(0,{true},{first.offer(it)},{},rank=a)
        val guest=LanDuelLink(1,{true},{second.offer(it)},{},rank=b)
        try{
            assertTrue(a.record(shared){true});assertTrue(a.record(private){true})
            assertTrue(b.standings().isEmpty())
            assertFalse(b.mergeFrom(ka,listOf(shared.encode(),private.encode())){true})
            assertTrue(b.standings().isEmpty())
            assertFalse(b.mergeFrom(ka,listOf(shared.encode(),shared.encode())){true})
            assertTrue(b.standings().isEmpty())
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            guest.guest(checkNotNull(LanDuelInvite.parse(checkNotNull(invites.poll(15,TimeUnit.SECONDS)),true))){}
            assertEquals(checkNotNull(first.poll(30,TimeUnit.SECONDS)),checkNotNull(second.poll(30,TimeUnit.SECONDS)))
            assertEquals(1,b.standings().single().matches)
            assertEquals(3,b.standings().single().peerPoints)
            assertEquals(2,a.standings().size)
            assertEquals(listOf(shared.encode()),a.exportFor(kb){true})
            assertTrue(b.mergeFrom(ka,listOf(shared.encode())){true})
            assertEquals(1,b.standings().single().matches)
            val changed=LanRankingVault.sessionChallenge(shared.hostNonce,shared.guestNonce,ka,kb,0)
            val sig=a.signChallenge(shared.hostNonce,shared.guestNonce,ka,kb,0){true}
            assertTrue(LanMatchProof.verify(ka,changed,sig))
            assertFalse(LanMatchProof.verify(ka,LanRankingVault.sessionChallenge(shared.hostNonce,java.util.UUID.randomUUID().toString(),ka,kb,0),sig))
        }finally{
            host.stop();guest.stop()
            for(id in ids){
                context.deleteSharedPreferences("lan_rank_"+id)
                java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.lan.rank."+id)}
            }
        }
    }
}
