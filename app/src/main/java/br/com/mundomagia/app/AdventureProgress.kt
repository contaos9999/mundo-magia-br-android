package br.com.mundomagia.app
import android.content.Context
import androidx.room.withTransaction
import br.com.mundomagia.domain.*
import org.json.JSONObject

object AdventureProgress {
    fun checked(row:AdventureProgressRow):AdventureSave {
        val story=AdventureBook.stories.single{it.id==row.story}
        return AdventureSave(row.version,row.story,row.node,row.paused).also{AdventureRun(story,it)}
    }
    /** Read legacy progress only when no relational value exists; never replace newer data. */
    suspend fun migrateLegacy(context:Context,db:LocalDatabase){
        db.withTransaction{
            val dao=db.dao()
            for(profile in dao.profiles()){
                val prefs=context.getSharedPreferences("adventures_"+profile.id,Context.MODE_PRIVATE)
                for(story in AdventureBook.stories){
                    if(dao.adventure(profile.id,story.id)!=null)continue
                    val raw=prefs.getString(story.id,null)?:continue
                    val j=JSONObject(raw)
                    val row=AdventureProgressRow(profile.id,j.getString("story"),j.getInt("version"),j.getString("node"),j.getBoolean("paused"))
                    require(row.story==story.id);checked(row);dao.importLegacyAdventure(row)
                }
            }
        }
    }
}
