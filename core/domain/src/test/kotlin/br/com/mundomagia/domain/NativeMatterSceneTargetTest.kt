package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class NativeMatterSceneTargetTest {
    @Test fun canonicalFabricAndNodeEndpoint(){
        val ref=NativeMatterSceneTarget.fabricReference(-1L)
        assertEquals("matter-fabric:ffffffffffffffff",ref)
        assertEquals("matter-fabric:1",NativeMatterSceneTarget.fabricReference(1))
        assertFails{NativeMatterSceneTarget.fabricReference(0)}
        val target=assertNotNull(NativeMatterSceneTarget.parse(ref,"9223372036854775807/65534"))
        assertEquals(Long.MAX_VALUE,target.node)
        assertEquals(65534,target.endpoint)
        assertEquals(ref,target.fabric)
        for(bad in listOf("matter-fabric:0","matter-fabric:01","matter-fabric:ABC","matter-fabric:10000000000000000","https://matter.lan","matter-fabric:1 ","matter-fabric:1/"))
            assertNull(NativeMatterSceneTarget.parse(bad,"1/1"))
        for(bad in listOf("0/1","01/1","1/01","1/0","1/65535","9223372036854775808/1","1/1/2","-1/1","1/1 ","light.a","1/%31","1/１"))
            assertNull(NativeMatterSceneTarget.parse(ref,bad))
        assertNotNull(NativeMatterSceneTarget.parse(ref,"1/1"))
    }
}
