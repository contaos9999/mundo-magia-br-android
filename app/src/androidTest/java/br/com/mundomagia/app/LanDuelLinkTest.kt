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
    @Test fun twoRealTlsPeersAgreeWithEngineAndRejectWrongTurns(){
        val invites=LinkedBlockingQueue<String>()
        val first=LinkedBlockingQueue<DuelState>();val second=LinkedBlockingQueue<DuelState>()
        val host=LanDuelLink(0,{true},{first.offer(it)},{})
        val guest=LanDuelLink(1,{true},{second.offer(it)},{})
        try{
            host.host("127.0.0.1",0,{it.isLoopbackAddress},{invites.offer(it)})
            val code=checkNotNull(invites.poll(12,TimeUnit.SECONDS))
            assertNull(LanDuelInvite.parse(code))
            val invite=checkNotNull(LanDuelInvite.parse(code,true))
            guest.guest(invite){}
            var a=checkNotNull(first.poll(12,TimeUnit.SECONDS));var b=checkNotNull(second.poll(12,TimeUnit.SECONDS))
            assertEquals(a,b)
            while(a.outcome==null){
                val current=if(a.turn%2==0)host else guest
                val other=if(a.turn%2==0)guest else host
                assertFalse(other.submit(DuelMove.ATTACK))
                assertTrue(current.submit(DuelMove.ATTACK))
                a=checkNotNull(first.poll(12,TimeUnit.SECONDS));b=checkNotNull(second.poll(12,TimeUnit.SECONDS))
                assertEquals(a,b)
            }
            assertEquals(DuelOutcome.FIRST_WINS,a.outcome)
            assertFalse(host.submit(DuelMove.ATTACK));assertFalse(guest.submit(DuelMove.ATTACK))
        }finally{host.stop();guest.stop()}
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
}
