package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*
import java.util.UUID

class Phase03TransportTest {
    @Test fun serialSlotRejectsWrongKindOldLinkAndObsoleteTimeout() {
        val slot=GattOperationSlot()
        val old=Any()
        val current=Any()
        val first=checkNotNull(slot.begin(old,GattOperation.SUBSCRIBE))
        assertNull(slot.begin(old,GattOperation.READ_BATTERY))
        assertFalse(slot.complete(old,GattOperation.WRITE_COMMAND))
        assertTrue(slot.complete(old,GattOperation.SUBSCRIBE))
        assertFalse(slot.complete(old,GattOperation.SUBSCRIBE))
        val read=checkNotNull(slot.begin(old,GattOperation.READ_BATTERY))
        assertFalse(slot.expire(first))
        assertFalse(slot.complete(old,GattOperation.SUBSCRIBE))
        assertTrue(slot.expire(read))
        assertFalse(slot.complete(old,GattOperation.READ_BATTERY))
        val write=checkNotNull(slot.begin(current,GattOperation.WRITE_COMMAND))
        assertFalse(slot.complete(old,GattOperation.WRITE_COMMAND))
        assertFalse(slot.expire(read))
        assertTrue(slot.complete(current,GattOperation.WRITE_COMMAND))
        assertFalse(slot.expire(write))
        val revoked=checkNotNull(slot.begin(current,GattOperation.WRITE_COMMAND))
        slot.clear()
        assertFalse(slot.expire(revoked))
        assertFalse(slot.complete(current,GattOperation.WRITE_COMMAND))
    }

    @Test fun driverRoutesOnlyVersionedCompatibleCommandsAndReports() {
        val registry=DriverRegistry.builtIn
        val wand=checkNotNull(registry.resolve(setOf(CasterKind.WAND.uuid(1)),1))
        val box=checkNotNull(registry.resolve(setOf(CasterKind.BOX.uuid(1)),1))
        assertNull(registry.resolve(setOf(wand.service),0))
        assertNull(registry.resolve(setOf(wand.service),2))
        assertNull(registry.resolve(emptySet()))
        assertNull(registry.resolve(setOf(wand.service,box.service)))
        assertContentEquals(CasterProtocol.startImu(CasterKind.WAND),wand.payload(LabAction.IMU_START))
        assertContentEquals(CasterProtocol.vibrate(CasterKind.WAND),wand.payload(LabAction.VIBRATION))
        assertNull(box.payload(LabAction.IMU_START))
        assertNull(box.payload(LabAction.IMU_STOP))
        assertNull(box.payload(LabAction.VIBRATION))
        assertNull(wand.payload(LabAction.BOX_STATUS,0x10))
        assertNull(box.payload(LabAction.BOX_STATUS,0xff))
        assertContentEquals(byteArrayOf(0x10),box.payload(LabAction.BOX_STATUS,0x10))
        assertContentEquals(CasterProtocol.ledProbe(),box.payload(LabAction.LED_PROBE))
        assertNull(wand.payload(LabAction.HOME))
        assertNull(box.payload(LabAction.VOLUME))
        assertNull(wand.payload(LabAction.LED_PROBE,0x10))
        assertEquals(CasterReport.Touch(15),wand.decode(byteArrayOf(0x10,15)))
        assertNull(box.decode(byteArrayOf(0x10,15)))
        assertEquals(CasterReport.BoxStatus(true,true,null),box.decode(byteArrayOf(0x10,3)))
        assertNull(wand.decode(byteArrayOf(0x2c,0,0,1)))
        val alternate=DriverDescriptor("fixture-only",1,CasterKind.WAND,UUID(1,1),UUID(1,2),UUID(1,3))
        val extended=DriverRegistry(registry.candidates()+alternate)
        assertEquals(alternate,extended.resolve(setOf(alternate.service)))
        assertNull(registry.resolve(setOf(alternate.service)))
        assertFails { alternate.copy(schemaVersion=2) }
    }

    @Test fun boxLossDoesNotAuthorizeReplayOrDisableIndependentSimulation() {
        val registry=DriverRegistry.builtIn
        val box=checkNotNull(registry.resolve(setOf(CasterKind.BOX.uuid(1))))
        val link=Any()
        val slot=GattOperationSlot()
        val policy=LabSecurity()
        val token=policy.bind(box.kind)
        assertTrue(policy.grant(token,true,100))
        assertTrue(policy.allow(LabAction.BOX_STATUS,Source.REAL,101,true))
        assertNotNull(slot.begin(link,GattOperation.WRITE_COMMAND))
        assertFalse(policy.allow(LabAction.IMU_START,Source.REAL,102,true))
        slot.clear()
        policy.bind(null)
        assertFalse(slot.complete(link,GattOperation.WRITE_COMMAND))
        assertFalse(policy.grant(token,true,103))
        assertFalse(policy.allow(LabAction.LED_PROBE,Source.REAL,104,true))
        val fake=SimulatedWand()
        val simulation=SessionPolicy()
        simulation.start("virtual")
        val event=SpellConfirmed(Envelope(sessionId="virtual",profileId="fixture",source=Source.SIMULATED,
            monotonicTimeMs=110),"lab.line.up",.95,Context.LAB)
        val effect=EffectIntent(event,Capability.LED,40,1000)
        assertTrue(simulation.allowSimulation(effect,110))
        assertTrue(fake.render(effect))
        assertFalse(simulation.allowSimulation(effect,110))
        assertFalse(policy.allow(LabAction.LED_PROBE,Source.SIMULATED,110,true))
        fake.disconnect()
        assertNull(fake.lastEffect)
    }
}
