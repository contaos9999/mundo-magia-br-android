package br.com.mundomagia.domain

import org.junit.Test
import org.junit.Assert.*

class SchoolStudyContentTest {
    @Test fun completeUniqueGuidancePreservesCredits(){
        val lessons=SchoolBook.allLessons
        assertEquals(28,lessons.size)
        assertEquals(28,lessons.map{it.story}.toSet().size)
        assertEquals(lessons.map{it.id}.toSet(),SchoolStudyContent.guides.keys)
        assertEquals(28,SchoolStudyContent.guides.values.toSet().size)
        assertTrue(lessons.all{it.story.length in 40..500 && !it.story.contains("propõe um desafio de conhecimento")})
        assertTrue(SchoolStudyContent.guides.values.all{it.length in 30..500})
        assertNull(SchoolStudyContent.guidance("unknown"))
        assertEquals(1,SchoolBook.rulesVersion)
        var done=emptySet<String>()
        repeat(28){
            val lesson=checkNotNull(SchoolBook.progress(done).nextLesson)
            assertTrue(SchoolBook.correct(lesson.id,lesson.answer,done))
            done=done+lesson.id
            assertFalse(SchoolBook.correct(lesson.id,lesson.answer,done))
        }
        assertNull(SchoolBook.progress(done).nextLesson)
        assertTrue(SchoolBook.valid(done))
    }
}
