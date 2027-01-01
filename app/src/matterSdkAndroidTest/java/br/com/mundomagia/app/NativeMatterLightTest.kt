package br.com.mundomagia.app

import matter.tlv.AnonymousTag
import matter.tlv.ContextSpecificTag
import matter.tlv.TlvReader
import matter.tlv.TlvWriter
import org.junit.Test
import kotlin.test.*

@OptIn(ExperimentalUnsignedTypes::class)
class NativeMatterLightTest {
    private fun descriptor(vararg types:ULong):ByteArray{
        val writer=TlvWriter().startArray(AnonymousTag)
        for(type in types)writer.startStructure(AnonymousTag).put(ContextSpecificTag(0),type).put(ContextSpecificTag(1),1u).endStructure()
        return writer.endArray().getEncoded()
    }
    @Test fun descriptorAllowsOnlyRecognizedLightingEndpoints(){
        for(type in listOf(0x100uL,0x101uL,0x10cuL,0x10duL))assertTrue(NativeMatterLight.isLight(descriptor(type)))
        for(type in listOf(0uL,0x10auL,0x301uL,0xffffuL))assertFalse(NativeMatterLight.isLight(descriptor(type)))
        assertFalse(NativeMatterLight.isLight(descriptor(0x100uL,0x10auL)))
        assertFalse(NativeMatterLight.isLight(descriptor()))
        assertFalse(NativeMatterLight.isLight(descriptor(0x100uL)+byteArrayOf(0)))
        assertFalse(NativeMatterLight.isLight(descriptor(0x100uL).dropLast(1).toByteArray()))
    }
    @Test fun levelPayloadUsesExactProtocolFields(){
        for(level in 1..254){
            val r=TlvReader(NativeMatterLight.levelPayload(level));r.enterStructure(AnonymousTag)
            assertEquals(level.toUByte(),r.getUByte(ContextSpecificTag(0)))
            assertEquals(0u.toUShort(),r.getUShort(ContextSpecificTag(1)))
            assertEquals(0u.toUByte(),r.getUByte(ContextSpecificTag(2)))
            assertEquals(0u.toUByte(),r.getUByte(ContextSpecificTag(3)))
            r.exitContainer();assertTrue(r.isEndOfTlv())
        }
        assertFails{NativeMatterLight.levelPayload(0)};assertFails{NativeMatterLight.levelPayload(255)}
    }
}
