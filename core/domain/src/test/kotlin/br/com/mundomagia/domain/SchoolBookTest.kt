package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class SchoolBookTest {
 @Test fun sevenYearsPrerequisitesAndNoDuplicateCredit(){
    var completed=setOf<String>()
    assertFalse(SchoolBook.correct("year7-final",0,completed))
    for(lesson in SchoolBook.allLessons){
        assertEquals(lesson.id,SchoolBook.progress(completed).nextLesson?.id)
        assertFalse(SchoolBook.correct(lesson.id,(lesson.answer+1)%3,completed))
        assertTrue(SchoolBook.correct(lesson.id,lesson.answer,completed))
        completed=completed+lesson.id
        assertFalse(SchoolBook.correct(lesson.id,lesson.answer,completed))
    }
    assertEquals(28,SchoolBook.progress(completed).medals.size)
    assertEquals(15,SchoolBook.progress(completed).companionLevel)
    assertNull(SchoolBook.progress(completed).nextLesson)
 }
 @Test fun legacyCreditsRemainValid(){
    val old=SchoolBook.lessons.map{it.id}.toSet();assertTrue(SchoolBook.valid(old));assertEquals("advanced-1-light",SchoolBook.progress(old).nextLesson?.id);assertFalse(SchoolBook.correct("advanced-7-exam",0,old))
 }
 @Test fun invalidProgressRejected(){
    assertFalse(SchoolBook.valid(setOf("year7-final")))
    assertFalse(SchoolBook.valid(setOf("not-a-lesson")))
    assertFails{SchoolBook.progress(setOf("year7-final"))}
 }
}
