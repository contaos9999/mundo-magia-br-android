package br.com.mundomagia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.net.NetworkInterface
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class AdvancedLocalTest{
 @Test fun encryptedPhysicalModelRoundTripAndRollback(){
    val ctx=ApplicationProvider.getApplicationContext<Context>()
    val profile=UUID.randomUUID().toString()
    val vault=PhysicalModelVault(ctx,profile)
    fun model(version:Int)=PhysicalTemplateModel(version,LabGesture.entries.associateWith{g->ImuFeature(List(96){i->if(i%6==g.ordinal)version*.2 else 0.0})})
    try{
        assertNull(vault.read());assertTrue(vault.save(model(1)))
        assertEquals(model(1),PhysicalModelVault(ctx,profile).read())
        assertFalse(vault.rollback())
        assertEquals(model(1), vault.read())
        val stored=ctx.getSharedPreferences("physical_model_"+profile,Context.MODE_PRIVATE).getString("active",null)!!
        assertFalse(stored.contains("templates"));assertTrue(vault.save(model(2)))
        assertEquals(model(2),vault.read());assertTrue(vault.rollback());assertEquals(model(1),vault.read())
    }finally{ctx.deleteSharedPreferences("physical_model_"+profile)}
 }
 @Test fun modelCalibrationAssociationSurvivesReopenAndRollbackWithoutUpgradingLegacyModel() {
    val context=ApplicationProvider.getApplicationContext<Context>()
    val first=UUID.randomUUID().toString()
    val second=UUID.randomUUID().toString()
    val a=PhysicalImuCalibration(listOf(1.0,2.0,3.0),listOf(0.0,0.0,1000.0),10.0)
    val b=a.copy(gravity=listOf(1000.0,0.0,0.0))
    val rows=LabGesture.entries.associateWith{g->ImuFeature(List(96){i->if(i%6==g.ordinal).8 else 0.0})}
    try {
        val vault=PhysicalModelVault(context,first)
        val legacy=PhysicalTemplateModel(1,rows)
        assertTrue(vault.save(legacy))
        assertEquals(legacy,PhysicalModelVault(context,first).read())
        assertFalse(checkNotNull(vault.read()).compatibleWith(a))
        val model=PhysicalTemplateModel(2,rows,a)
        assertTrue(vault.save(model))
        assertTrue(vault.saveCalibration(b))
        val reopened=PhysicalModelVault(context,first)
        assertEquals(model,reopened.read())
        assertEquals(b,reopened.readCalibration())
        assertFalse(checkNotNull(reopened.read()).compatibleWith(b))
        assertTrue(checkNotNull(reopened.read()).compatibleWith(a))
        val encrypted=context.getSharedPreferences("physical_model_"+first,Context.MODE_PRIVATE).getString("active",null)
        assertNotNull(encrypted)
        assertFalse(encrypted.orEmpty().contains("calibration"))
        assertTrue(context.getSharedPreferences("physical_model_"+second,Context.MODE_PRIVATE).edit().putString("active",encrypted).commit())
        assertThrows(javax.crypto.AEADBadTagException::class.java){PhysicalModelVault(context,second).read()}
        assertTrue(reopened.rollback())
        assertEquals(legacy,reopened.read())
        assertFalse(checkNotNull(reopened.read()).compatibleWith(a))
    } finally {
        context.deleteSharedPreferences("physical_model_"+first)
        context.deleteSharedPreferences("physical_model_"+second)
    }
 }
 @Test fun stationaryCalibrationPersistsEncryptedForOnlyItsWandBinding() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val first = UUID.randomUUID().toString()
    val second = UUID.randomUUID().toString()
    val calibration = PhysicalImuCalibration(listOf(1.0, 2.0, 3.0), listOf(0.0, 0.0, 1000.0), 10.0)
    try {
        val vault = PhysicalModelVault(context, first)
        assertTrue(vault.saveCalibration(calibration))
        assertEquals(calibration, PhysicalModelVault(context, first).readCalibration())
        assertNull(PhysicalModelVault(context, second).readCalibration())

        val preferences = context.getSharedPreferences("physical_model_" + first, Context.MODE_PRIVATE)
        val encrypted = preferences.getString("stationary_calibration", null)
        assertNotNull(encrypted)
        assertFalse(encrypted.orEmpty().contains("intervalMs"))

        val other = context.getSharedPreferences("physical_model_" + second, Context.MODE_PRIVATE)
        assertTrue(other.edit().putString("stationary_calibration", encrypted).commit())
        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            PhysicalModelVault(context, second).readCalibration()
        }
    } finally {
        context.deleteSharedPreferences("physical_model_" + first)
        context.deleteSharedPreferences("physical_model_" + second)
    }
 }
 @Test fun authenticatedLocalSocketTransfersActualFrame(){
    val ip=NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}.mapNotNull{TvWire.privateIp(it.hostAddress.orEmpty())}.firstOrNull()
    assertNotNull("Emulator must expose a private IPv4 interface",ip)
    val listening=CountDownLatch(1);val received=CountDownLatch(1);val value=AtomicReference<TvFrame>()
    val address=checkNotNull(ip)
    val a=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
    val b=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
    a.bindProfile("local-a")
    val local=a.securityContext()
    val now=android.os.SystemClock.elapsedRealtime()
    val game=checkNotNull(VirtualDuel.authorized("match","local-a","virtual-bot",now,a,local))
    val sendTarget=protectedActionTarget("tv-lan-send",address)
    val receiveTarget=protectedActionTarget("tv-lan-receive",address)
    val sg=checkNotNull(a.issue(a.generation(),ProtectedScope.TV_LAN_DISPLAY,sendTarget,true,true))
    val rg=checkNotNull(b.issue(b.generation(),ProtectedScope.TV_LAN_DISPLAY,receiveTarget,true,true))
    val lost=CountDownLatch(1)
    val network=object:TvNetworkGate{
        override fun active()=true
        override fun accepts(peer:java.net.InetAddress)=peer.hostAddress==address
        override fun bind(socket:java.net.Socket){socket.bind(java.net.InetSocketAddress(address,0))}
    }
    val sender=TvLanSender(address,a,sg,a.securityContext(),network){s->if(s.startsWith("Aguardando receptor"))listening.countDown()}
    assertTrue(game.playAuthorized(DuelEvent("one","match","local-a",0,DuelMove.ATTACK,Source.SIMULATED,br.com.mundomagia.domain.Context.GAME,now),now,a,local))
    val expected=TvFrame.from(game.state);sender.update(expected)
    val receiver=TvLanReceiver(address,TvWire.parseKey(sender.code)!!,b,rg,b.securityContext(),network,{f->value.set(f);received.countDown()},{status->if(status.startsWith("Transmissão encerrada")||status.startsWith("Sessão encerrada"))lost.countDown()})
    try{
        sender.start();assertTrue("Local server did not bind",listening.await(10,TimeUnit.SECONDS))
        receiver.start();assertTrue("Authenticated frame not received",received.await(10,TimeUnit.SECONDS))
        assertEquals(expected,value.get())
        val duplicateStatuses=mutableListOf<String>()
        val duplicateSender=TvLanSender(address,a,sg,a.securityContext(),network){duplicateStatuses.add(it)}
        duplicateSender.start()
        assertEquals(listOf("Sessão encerrada: autorização central recusada."),duplicateStatuses)
        assertTrue(duplicateSender.key.all{it==0.toByte()})
        val duplicateKey=ByteArray(16){7}
        val duplicateReceiver=TvLanReceiver(address,duplicateKey,b,rg,b.securityContext(),network,{fail("Replayed receiver delivered a frame")},{duplicateStatuses.add(it)})
        duplicateReceiver.start()
        assertTrue(duplicateKey.all{it==0.toByte()})
        assertEquals(2,duplicateStatuses.size)
        assertTrue(a.allows(sg,ProtectedScope.TV_LAN_DISPLAY,sendTarget))
        assertTrue(b.allows(rg,ProtectedScope.TV_LAN_DISPLAY,receiveTarget))
        val before=game.state
        a.revoke(sg)
        assertTrue("Receiver did not observe loss of real socket",lost.await(10,TimeUnit.SECONDS))
        assertFalse(a.allows(sg,ProtectedScope.TV_LAN_DISPLAY,sendTarget))
        sender.stop();sender.start();assertTrue(sender.key.all{it==0.toByte()})
        receiver.stop();receiver.start()
        assertEquals(before,game.state)
        val next=android.os.SystemClock.elapsedRealtime()
        assertTrue(game.playAuthorized(DuelEvent("two","match","virtual-bot",1,DuelMove.DEFEND,Source.SIMULATED,br.com.mundomagia.domain.Context.GAME,next),next,a,local))
        assertEquals(2,game.state.turn)
        a.revokeAll();assertFalse(game.isAuthorized(a,local))
    }finally{a.revokeAll();b.revokeAll();receiver.stop();sender.stop()}
 }
}
