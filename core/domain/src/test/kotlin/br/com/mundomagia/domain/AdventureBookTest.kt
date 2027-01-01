package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class AdventureBookTest{
 @Test fun allStoriesBothBranchesResumeAndFinish(){
    assertEquals(16,AdventureBook.stories.size)
    assertEquals(16,AdventureBook.stories.map{it.title}.toSet().size)
    for(s in AdventureBook.stories)for(way in 0..1)for(ending in 0..1){
        val r=AdventureRun(s);r.choose(way)
        while(r.node.id!="after"){
            val before=r.node
            for(wrong in before.choices.indices.drop(1)){assertEquals(before.choices[wrong].feedback,r.choose(wrong));assertEquals(before.id,r.node.id)}
            r.pause(true);r.choose(0);assertEquals(before.id,r.node.id)
            val resumed=AdventureRun(s,r.save());assertTrue(resumed.paused);resumed.pause(false)
            assertEquals("Muito bem!",resumed.choose(0));assertNotEquals(before.id,resumed.node.id)
            r.pause(false);r.choose(0);assertEquals(resumed.node.id,r.node.id)
            assertEquals(r.node.id=="after",r.node.lit,"A cena só muda com o grande feitiço")
        }
        r.choose(ending);assertTrue(r.node.complete&&r.node.lit)
        assertEquals(listOf("end","end_alt")[ending],AdventureRun(s,r.save()).node.id)
    }
 }
 @Test fun oldSavedPlacesStillOpen(){
    val before=mapOf("garden-bridge" to listOf("start","bridge","garden","finish","end","end_alt"),"library" to listOf("start","shelf","map","door","end","end_alt"),
        "observatory" to listOf("start","stairs","garden","star","end","end_alt"),"river" to listOf("start","bridge","boat","shield","end","end_alt"))
    assertEquals(before.keys.toList(),AdventureBook.stories.take(4).map{it.id})
    for((id,nodes) in before)for(node in nodes)AdventureRun(AdventureBook.stories.single{it.id==id},AdventureSave(1,id,node,false))
 }
 @Test fun everyTextCanBeReadAloudAndEverySpellCanBeCast(){
    for(s in AdventureBook.stories){
        assertTrue(s.line.isNotBlank())
        for(n in s.nodes){
            assertTrue(n.text.length in 20..240,s.id+":"+n.id)
            assertTrue(n.text.none{it.isISOControl()||it=='\u2014'})
            val spells=AdventureSpellChoices.options(n)
            // A question of magic has only magic for an answer; a riddle has none.
            assertTrue(spells.isEmpty()||spells.size==n.choices.size,s.id+":"+n.id)
            assertEquals(n.choices.indices.toSet(),s.shown(n).toSet())
            assertEquals(s.shown(n),s.shown(n))
        }
        assertTrue(AdventureSpellChoices.options(s.nodes.single{n->n.choices.any{it.next=="after"}}).isNotEmpty())
    }
    val places=AdventureBook.stories.flatMap{s->s.nodes.filter{n->n.choices.any{it.next==null}}.map{s.shown(it).indexOf(0)}}
    assertTrue((0..2).all{it in places},"A resposta certa não pode estar sempre no mesmo lugar")
 }
 @Test fun incompatibleSaveRejected(){
    val s=AdventureBook.stories.first()
    assertFails{AdventureRun(s,AdventureSave(99,s.id,s.start,false))}
    assertFails{AdventureRun(s,AdventureSave(1,s.id,"unknown",false))}
 }
}
