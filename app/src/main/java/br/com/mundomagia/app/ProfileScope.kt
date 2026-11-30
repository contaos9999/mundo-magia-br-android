package br.com.mundomagia.app
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.room.withTransaction

data class ProfileSnapshot(val profiles:List<ProfileRow>,val active:ProfileRow?,val attempts:Int,val successes:Int,val favorites:Set<String>)
object ProfileSnapshots{
    suspend fun load(db:LocalDatabase,id:String?):ProfileSnapshot=db.withTransaction{
        val dao=db.dao()
        val profiles=dao.profiles()
        val active=id?.let{requested->profiles.singleOrNull{it.id==requested}}
        ProfileSnapshot(profiles,active,active?.let{dao.attempts(it.id)}?:0,active?.let{dao.successes(it.id)}?:0,active?.let{dao.favorites(it.id).toSet()}?:emptySet())
    }
}
@Composable fun ProfileScopedContent(profileId:String,content:@Composable ()->Unit){
    key(profileId){content()}
}
