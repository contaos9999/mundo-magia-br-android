package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SchoolMaterialTest{
    @Test fun completeRealObjectivesAndObserveUniqueRewardsAndCompanionChange()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        try{
            db.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"));db.dao().createProfile(ProfileRow(q,"Outro","LEFT"))
            suspend fun progress(id:String)=CompanionRewards.evaluate(checkNotNull(db.dao().companionFacts(id).first()))
            val initial=progress(p)
            val first=checkNotNull(SchoolBook.progress(emptySet()).nextLesson)
            val wrong=first.options.indices.first{it!=first.answer}
            assertFalse(SchoolProgressRepository.submit(db,p,first.id,wrong,1).credited)
            assertEquals(initial,progress(p))
            var completed=emptySet<String>()
            for(i in SchoolBook.allLessons.indices){
                val next=checkNotNull(SchoolBook.progress(completed).nextLesson)
                val result=SchoolProgressRepository.submit(db,p,next.id,next.answer,(i+2).toLong())
                assertTrue(result.credited);completed=result.completed
                assertFalse(SchoolProgressRepository.submit(db,p,next.id,next.answer,(i+2).toLong()).credited)
                assertEquals(completed.size,db.dao().schoolCredits(p).size)
                if(i==0)assertEquals(listOf("school.first"),progress(p).medals.map{it.id})
            }
            val final=progress(p)
            assertEquals(SchoolBook.allLessons.size,completed.size)
            assertEquals(setOf("school.first","school.all"),final.medals.map{it.id}.toSet())
            assertEquals(2,final.medals.size)
            assertTrue(final.level>initial.level);assertNotEquals(initial.stage,final.stage)
            assertEquals(initial,progress(q))
        }finally{db.close()}
        Unit
    }
}
