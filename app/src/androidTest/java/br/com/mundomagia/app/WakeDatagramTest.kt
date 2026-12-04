package br.com.mundomagia.app

import br.com.mundomagia.domain.ProtectedScope
import br.com.mundomagia.domain.ProtectedSessionAuthority
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.StandardProtocolFamily
import java.nio.channels.DatagramChannel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class WakeDatagramTest {
    @Test fun revocationBeforeDispatchPreventsDatagramAndAcceptedPacketIsNotRetracted() {
        val authority=ProtectedSessionAuthority{100L}
        val packet=byteArrayOf(1,2,3)
        val loopback=InetAddress.getByName("127.0.0.1")
        DatagramSocket(0,loopback).use{receiver->
            receiver.soTimeout=2_000
            DatagramChannel.open(StandardProtocolFamily.INET).use{channel->
                channel.configureBlocking(false)
                val target=InetSocketAddress(loopback,receiver.localPort)
                val first=checkNotNull(authority.issue(authority.generation(),ProtectedScope.TV_POWER,"tv",true,true))
                assertTrue(WakeDatagram.send(channel,packet,target){send->
                    authority.dispatch(first,ProtectedScope.TV_POWER,"tv",send)
                })
                authority.revoke(first)
                val received=DatagramPacket(ByteArray(16),16)
                receiver.receive(received)
                assertArrayEquals(packet,received.data.copyOf(received.length))
                receiver.soTimeout=500

                val pending=CountDownLatch(1)
                val release=CountDownLatch(1)
                val second=checkNotNull(authority.issue(authority.generation(),ProtectedScope.TV_POWER,"tv",true,true))
                val pool=Executors.newSingleThreadExecutor()
                try {
                    val result=pool.submit<Boolean>{
                        WakeDatagram.send(channel,packet,target){send->
                            pending.countDown()
                            check(release.await(5,TimeUnit.SECONDS))
                            authority.dispatch(second,ProtectedScope.TV_POWER,"tv",send)
                        }
                    }
                    assertTrue(pending.await(5,TimeUnit.SECONDS))
                    authority.revoke(second)
                    release.countDown()
                    assertFalse(result.get(5,TimeUnit.SECONDS))
                    try {
                        receiver.receive(DatagramPacket(ByteArray(16),16))
                        fail("A datagram was sent after revocation")
                    } catch(_:SocketTimeoutException) {
                    }
                } finally {
                    release.countDown()
                    pool.shutdownNow()
                }
            }
        }
    }
}
