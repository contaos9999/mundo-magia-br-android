package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class MatterCrlPointIdentityTest {
    @Test fun sharedPaaUsesCertificateScopeNotTheDeviceVendorAsRegistryOperator(){
        assertTrue(MatterCrlPointIdentity.matches(true,null,null,5185,0,4911,7))
        assertTrue(MatterCrlPointIdentity.matches(true,null,null,5185,0,4994,7))
        assertTrue(MatterCrlPointIdentity.matches(true,4742,null,4742,0,4742,7))
        assertFalse(MatterCrlPointIdentity.matches(true,4742,null,5185,0,4742,7))
        assertFalse(MatterCrlPointIdentity.matches(true,4742,null,4742,0,4911,7))
        assertFalse(MatterCrlPointIdentity.matches(true,null,null,5185,7,4911,7))
        assertFalse(MatterCrlPointIdentity.matches(true,null,7,5185,0,4911,7))
    }
    @Test fun paiStillRequiresExactManufacturerAndProductScope(){
        assertTrue(MatterCrlPointIdentity.matches(false,4911,null,4911,0,4911,7))
        assertTrue(MatterCrlPointIdentity.matches(false,4911,7,4911,7,4911,7))
        assertFalse(MatterCrlPointIdentity.matches(false,null,null,4911,0,4911,7))
        assertFalse(MatterCrlPointIdentity.matches(false,4911,null,5185,0,4911,7))
        assertFalse(MatterCrlPointIdentity.matches(false,4911,8,4911,8,4911,7))
        assertFalse(MatterCrlPointIdentity.matches(false,4911,null,4911,7,4911,7))
        assertFalse(MatterCrlPointIdentity.matches(false,4911,7,4911,0,4911,7))
        assertFalse(MatterCrlPointIdentity.matches(false,4911,null,4911,0,65524,7))
    }
}
