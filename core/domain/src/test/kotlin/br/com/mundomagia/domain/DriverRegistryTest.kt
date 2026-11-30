package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
import java.util.UUID
class DriverRegistryTest {
 @Test fun rejectsUnknownAndAmbiguousServices(){
    val r=DriverRegistry.builtIn
    assertNull(r.resolve(emptySet()))
    assertNull(r.resolve(setOf(UUID.randomUUID())))
    assertEquals(CasterKind.WAND,r.resolve(setOf(CasterKind.WAND.uuid(1)))?.kind)
    assertEquals(CasterKind.BOX,r.resolve(setOf(CasterKind.BOX.uuid(1)))?.kind)
    assertNull(r.resolve(setOf(CasterKind.WAND.uuid(1),CasterKind.BOX.uuid(1))))
    assertFails{DriverRegistry(listOf(r.candidates().first(),r.candidates().first()))}
 }
 @Test fun cameraAndArAreOptional(){
    assertEquals(VisualMode.TWO_DIMENSIONAL,VisualFallback.choose(VisualMode.AUGMENTED,false,true))
    assertEquals(VisualMode.TWO_DIMENSIONAL,VisualFallback.choose(VisualMode.AUGMENTED,true,false))
    assertEquals(VisualMode.AUGMENTED,VisualFallback.choose(VisualMode.AUGMENTED,true,true))
 }
}
