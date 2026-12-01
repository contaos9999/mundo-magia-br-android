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
    val sender=TvLanSender(ip!!){s->if(s.startsWith("Aguardando receptor"))listening.countDown()}
    val expected=TvFrame(80,60,2,0);sender.update(expected)
    val receiver=TvLanReceiver(ip,TvWire.parseKey(sender.code)!!,{f->value.set(f);received.countDown()},{})
    try{
        sender.start();assertTrue("Local server did not bind",listening.await(10,TimeUnit.SECONDS))
        receiver.start();assertTrue("Authenticated frame not received",received.await(10,TimeUnit.SECONDS))
        assertEquals(expected,value.get())
    }finally{receiver.stop();sender.stop()}
 }
}
