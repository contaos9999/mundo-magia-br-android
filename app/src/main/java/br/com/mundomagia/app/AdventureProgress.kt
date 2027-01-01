package br.com.mundomagia.app
import android.content.Context
import br.com.mundomagia.domain.*
import org.json.JSONObject

object AdventureProgress {
    suspend fun persist(db:LocalDatabase,profileId:String,prior:AdventureSave?,next:AdventureSave):Boolean=
        persistChecked(db,profileId,prior,next){true}

    /** The UI must not recapture a newer context after a suspended write. */
    suspend fun persistAuthorized(db:LocalDatabase,profileId:String,prior:AdventureSave?,next:AdventureSave,
        authority:ProtectedSessionAuthority,security:SecurityContext?):Boolean{
        val allowed={security?.profileId==profileId&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY}
        if(!allowed())return false
        return try{persistChecked(db,profileId,prior,next,allowed)}catch(_:ContextRevoked){false}
    }
    private class ContextRevoked:IllegalStateException("Adventure context revoked")
    private suspend fun persistChecked(db:LocalDatabase,profileId:String,prior:AdventureSave?,next:AdventureSave,
        allowed:()->Boolean):Boolean=db.withTransaction{
        if(!allowed())return@withTransaction false
        val dao=db.dao()
        val story=AdventureBook.stories.single{it.id==next.story}
        AdventureRun(story,next)
        val current=dao.adventure(profileId,next.story)?.let(::checked)
        if(current!=prior)return@withTransaction false
        val previous=AdventureRun(story,prior)
        val possible=next.node==previous.node.id || (!previous.paused&&!previous.node.complete&&previous.node.choices.any{it.next==next.node})
        if(!possible)return@withTransaction false
        if(!allowed())return@withTransaction false
        dao.saveAdventure(AdventureProgressRow(profileId,next.story,next.version,next.node,next.paused))
        if(next.node!=previous.node.id&&story.node(next.node)?.complete==true)HouseJourney.ending(db,profileId,story.id,next.node)
        if(!allowed())throw ContextRevoked()
        true
    }
    fun checked(row:AdventureProgressRow):AdventureSave {
        val story=AdventureBook.stories.single{it.id==row.story}
        return AdventureSave(row.version,row.story,row.node,row.paused).also{AdventureRun(story,it)}
    }
    /** Read legacy progress only when no relational value exists; never replace newer data. */
    suspend fun migrateLegacy(context:Context,db:LocalDatabase,authorized:()->Boolean={true},profileId:String?=null){
        db.withTransaction{
            check(authorized())
            val dao=db.dao()
            for(profile in dao.profiles().filter{profileId==null||it.id==profileId}){
                check(authorized())
                val prefs=context.getSharedPreferences("adventures_"+profile.id,Context.MODE_PRIVATE)
                for(story in AdventureBook.stories){
                    if(dao.adventure(profile.id,story.id)!=null)continue
                    val raw=prefs.getString(story.id,null)?:continue
                    val j=JSONObject(raw)
                    val row=AdventureProgressRow(profile.id,j.getString("story"),j.getInt("version"),j.getString("node"),j.getBoolean("paused"))
                    require(row.story==story.id);checked(row);check(authorized());dao.importLegacyAdventure(row)
                }
            }
            check(authorized())
        }
    }
}
