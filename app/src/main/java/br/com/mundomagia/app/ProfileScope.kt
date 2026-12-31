package br.com.mundomagia.app
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import br.com.mundomagia.domain.*

data class ProfileSnapshot(val profiles:List<ProfileRow>,val active:ProfileRow?,val attempts:Int,val successes:Int,val favorites:Set<String>)
object ProfileSnapshots{
    private class StaleContext:IllegalStateException()
    internal fun context(authority:ProtectedSessionAuthority,original:SecurityContext?)=ProfileContextDelivery.from(authority,original)
    private fun permits(authority:ProtectedSessionAuthority,context:SecurityContext?,profile:String?):Boolean =
        context?.profileId==profile&&authority.decisionForLocalContext(context)==PolicyDecision.LOCAL_ONLY
    /** The production profile consumer checks context before and after a Room read. */
    suspend fun loadAuthorized(db:LocalDatabase,id:String?,authority:ProtectedSessionAuthority,context:SecurityContext?):ProfileSnapshot?{
        if(!permits(authority,context,id))return null
        val next=load(db,id)
        return next.takeIf{permits(authority,context,id)}
    }
    /** A stale context at the final transaction check causes rollback, not a fictitious success. */
    private suspend fun mutate(db:LocalDatabase,profile:String?,authority:ProtectedSessionAuthority,context:SecurityContext?,block:suspend ()->Unit):Boolean{
        if(!permits(authority,context,profile))return false
        return try{db.withTransaction{
            if(!permits(authority,context,profile))return@withTransaction false
            block()
            if(!permits(authority,context,profile))throw StaleContext()
            true
        }}catch(_:StaleContext){false}
    }
    suspend fun createAuthorized(db:LocalDatabase,row:ProfileRow,authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean =
        if(!validProfileHouse(row.house))false else mutate(db,context?.profileId,authority,context){db.dao().createProfile(row)}
    suspend fun updateAuthorized(db:LocalDatabase,row:ProfileRow,authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean =
        if(!validProfileHouse(row.house))false else mutate(db,row.id,authority,context){check(db.dao().updateProfile(row)==1)}
    suspend fun recordAuthorized(db:LocalDatabase,row:PracticeRow,authority:ProtectedSessionAuthority,context:SecurityContext?,
        delivery:ProfileContextDelivery?=ProfileSnapshots.context(authority,context)):Boolean {
        if(delivery?.matches(context,row.profileId)!=true)return false
        return mutate(db,row.profileId,authority,context){require(row.simulated);db.dao().recordAttempt(row)}
    }
    /** A guide records fundamental motions, not a new spell-history schema.
     * The attempt id is stable and the Room primary keys reject a repeated commit.
     */
    internal suspend fun recordGuideAuthorized(db:LocalDatabase,practice:CataloguePractice,attemptId:String,
        authority:ProtectedSessionAuthority,context:SecurityContext?,
        delivery:ProfileContextDelivery?=ProfileSnapshots.context(authority,context)):Boolean {
        val profile=context?.profileId?:return false
        if(delivery?.matches(context,profile)!=true)return false
        val steps=practice.completedTrace(profile)?:return false
        if(attemptId!=practice.attemptId)return false
        return try {
            mutate(db,profile,authority,context){
                val time=System.currentTimeMillis()
                steps.forEachIndexed{index,gesture->
                    val id=java.util.UUID.nameUUIDFromBytes(("catalogue:"+attemptId+":"+index).toByteArray(Charsets.UTF_8)).toString()
                    db.dao().recordAttempt(PracticeRow(id,profile,gesture.id,true,true,time))
                }
            }
        }catch(_:android.database.sqlite.SQLiteConstraintException){false}
    }
    /** What the real wand did right counts like the drawing on the screen: one line for each recognized movement. */
    internal suspend fun recordWandAuthorized(db:LocalDatabase,gestures:List<LabGesture>,attemptId:String,
        authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean {
        val profile=context?.profileId?:return false
        if(gestures.isEmpty()||gestures.size>3)return false
        return try {
            mutate(db,profile,authority,context){
                val time=System.currentTimeMillis()
                gestures.forEachIndexed{index,gesture->
                    val id=java.util.UUID.nameUUIDFromBytes(("wand:"+attemptId+":"+index).toByteArray(Charsets.UTF_8)).toString()
                    db.dao().recordAttempt(PracticeRow(id,profile,gesture.id,true,false,time))
                }
            }
        }catch(_:android.database.sqlite.SQLiteConstraintException){false}
    }
    suspend fun favoriteAuthorized(db:LocalDatabase,row:FavoriteRow,remove:Boolean,authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean =
        if(!Catalogue62Migration.validStoredId(row.spellId)||(!remove&&Catalogue62Migration.state(row.spellId)!=Catalogue62Migration.State.ACTIVE))false
        else mutate(db,row.profileId,authority,context){if(remove)db.dao().removeFavorite(row.profileId,row.spellId)else db.dao().addFavorite(row);Unit}

    suspend fun load(db:LocalDatabase,id:String?):ProfileSnapshot=db.withTransaction{
        val dao=db.dao()
        val profiles=dao.profiles()
        val active=id?.let{requested->profiles.singleOrNull{it.id==requested}}
        ProfileSnapshot(profiles,active,active?.let{dao.attempts(it.id)}?:0,active?.let{dao.successes(it.id)}?:0,active?.let{Catalogue62Migration.activeIds(dao.favorites(it.id))}?:emptySet())
    }
}
@Composable fun ProfileScopedContent(profileId:String,content:@Composable ()->Unit){
    key(profileId){content()}
}
