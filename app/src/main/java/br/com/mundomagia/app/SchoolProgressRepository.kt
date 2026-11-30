package br.com.mundomagia.app

import androidx.room.withTransaction
import br.com.mundomagia.domain.SchoolBook

data class SchoolSubmission(val completed:Set<String>,val message:String,val credited:Boolean)
object SchoolProgressRepository{
    suspend fun submit(db:LocalDatabase,profileId:String,lessonId:String,choice:Int,now:Long):SchoolSubmission=db.withTransaction{
        require(now>=0)
        val dao=db.dao()
        require(dao.profiles().any{it.id==profileId})
        val rows=dao.schoolCredits(profileId)
        require(rows.all{it.rulesVersion==SchoolBook.rulesVersion})
        val current=rows.map{it.lessonId}.toSet()
        val feedback=SchoolBook.feedback(lessonId,choice,current)
        if(!SchoolBook.correct(lessonId,choice,current))return@withTransaction SchoolSubmission(current,feedback,false)
        val lesson=SchoolBook.allLessons.single{it.id==lessonId}
        dao.recordSchoolCredit(SchoolCreditRow(profileId,lessonId,SchoolBook.rulesVersion,now))
        SchoolSubmission(current+lessonId,"Missão concluída. Medalha: "+lesson.medal,true)
    }
}
