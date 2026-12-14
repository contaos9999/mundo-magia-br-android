package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/** Raw-byte virtual evidence only. No real-origin grant is created. */
class Phase03DriverJourneyTest {
    private fun packet(index:Int,rows:List<ImuSample>):ByteArray {
        val bytes=ByteBuffer.allocate(4+12*rows.size).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put(0x2c.toByte()).putShort(index.toShort()).put(rows.size.toByte())
        rows.forEach { r -> listOf(r.gx,r.gy,r.gz,r.ax,r.ay,r.az).forEach { bytes.putShort(it.toShort()) } }
        return bytes.array()
    }
    private val still=ImuSample(3,-7,4,0,0,1000)
    private fun runAction(link:VirtualCasterTransport,action:LabAction,now:Long){
        assertTrue(link.submit(action,now,0))
        assertEquals(VirtualCompletion.COMPLETED,link.advance(now))
    }
    private fun stream(link:VirtualCasterTransport,rows:List<ImuSample>,start:Long,duplicate:Boolean=false):IndexedImuCapture {
        runAction(link,LabAction.IMU_START,start)
        val epoch=link.connection
        val touch=assertNotNull(link.frame(epoch,byteArrayOf(0x10,15),start))
        assertEquals(Source.SIMULATED,touch.source)
        val contacts=(touch.report as CasterReport.Touch).all
        val capture=IndexedImuCapture()
        rows.chunked(12).forEachIndexed { i,part ->
            val time=start+10+i*120L
            val frame=packet(i*12,part)
            val event=assertNotNull(link.frame(epoch,frame,time))
            assertEquals(Source.SIMULATED,event.source)
            capture.append(event.report as CasterReport.Imu,contacts,time)
            if(duplicate&&i==1){
                val replay=assertNotNull(link.frame(epoch,frame,time))
                capture.append(replay.report as CasterReport.Imu,contacts,time)
            }
        }
        runAction(link,LabAction.IMU_STOP,start+300)
        assertNull(link.frame(epoch,packet(0,rows.take(12)),start+301))
        return capture
    }

    @Test fun versionedDriverToRawImuCalibrationClassificationAndLocalEffect(){
        val original=DriverRegistry.builtIn
        val alternate=DriverDescriptor("virtual-alternate",1,CasterKind.WAND,UUID(2,1),UUID(2,2),UUID(2,3))
        val extended=DriverRegistry(original.candidates()+alternate)
        val unregistered=VirtualCasterTransport()
        assertFalse(unregistered.connectServices(setOf(alternate.service)))
        val unavailable=VirtualCasterTransport(extended)
        assertFalse(unavailable.connectServices(setOf(alternate.service),available=false))
        assertFalse(unavailable.connectServices(setOf(alternate.service),2))
        assertFalse(unavailable.connectServices(setOf(alternate.service,CasterKind.WAND.uuid(1))))
        fun exercise(registry:DriverRegistry,service:UUID):ImuFeature {
            val link=VirtualCasterTransport(registry)
            assertTrue(link.connectServices(setOf(service)))
            runAction(link,LabAction.SUBSCRIBE,0)
            val stationary=stream(link,List(36){still},100)
            val calibration=assertNotNull(stationary.finishStationary())
            assertEquals(listOf(3.0,-7.0,4.0),calibration.gyroBias)
            assertEquals(10.0,calibration.intervalMs)
            fun movement(direction:Int,amplitude:Int)=List(36){i->still.copy(gx=still.gx+direction*(i-4).coerceAtLeast(0)*amplitude)}
            val up=assertNotNull(stream(link,movement(1,90),500).finishTimed(calibration))
            val down=assertNotNull(stream(link,movement(-1,90),900).finishTimed(calibration))
            val model=PhysicalTemplateModel(1,LabGesture.entries.associateWith {
                when(it){LabGesture.UP->up.feature;LabGesture.DOWN->down.feature;else->ImuFeature(List(96){-.9})}
            })
            val candidate=assertNotNull(stream(link,movement(1,100),1300).finishTimed(calibration))
            assertEquals(LabGesture.UP,PhysicalTemplateLearning.classify(model,candidate.feature))
            assertNull(stream(link,movement(1,100),1700,duplicate=true).finishTimed(calibration))
            assertNull(stream(link,movement(1,100).map{it.copy(ax=1000,az=0)},2100).finishTimed(calibration))
            runAction(link,LabAction.LED_PROBE,2500)
            assertTrue(link.virtualLed)
            val epoch=link.connection
            link.disconnect()
            assertFalse(link.virtualLed)
            assertTrue(link.connectServices(setOf(service)))
            assertNull(link.frame(epoch,byteArrayOf(0x10,15),0))
            assertFalse(link.subscribed)
            assertFalse(link.submit(LabAction.LED_PROBE,0))
            assertEquals(Source.SIMULATED,link.source)
            return candidate.feature
        }
        assertEquals(exercise(original,CasterKind.WAND.uuid(1)),exercise(extended,alternate.service))
    }
}
