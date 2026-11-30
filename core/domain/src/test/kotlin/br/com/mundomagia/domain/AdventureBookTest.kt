package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class AdventureBookTest{
 @Test fun allStoriesBothBranchesResumeAndFinish(){
    assertEquals(3,AdventureBook.stories.size)
    for(s in AdventureBook.stories)for(route in 0..1){
        val r=AdventureRun(s);r.choose(route);val before=r.node.id
        r.choose(1);assertEquals(before,r.node.id)
        r.pause(true);r.choose(0);assertEquals(before,r.node.id)
        val resumed=AdventureRun(s,r.save());assertTrue(resumed.paused);resumed.pause(false)
        resumed.choose(0);resumed.choose(0);assertTrue(resumed.node.complete)
        assertEquals("end",AdventureRun(s,resumed.save()).node.id)
    }
 }
 @Test fun incompatibleSaveRejected(){
    val s=AdventureBook.stories.first()
    assertFails{AdventureRun(s,AdventureSave(99,s.id,s.start,false))}
    assertFails{AdventureRun(s,AdventureSave(1,s.id,"unknown",false))}
 }
}
