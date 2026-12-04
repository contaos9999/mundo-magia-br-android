package br.com.mundomagia.app

import android.content.Context
import androidx.room.withTransaction
import br.com.mundomagia.domain.*

/** Local data upgrade only. A schema or data migration never restores a transport grant.
 * The structural Room migration chain stays non-destructive and independent of volatile UI state. */
internal object LocalUpgrade{
    suspend fun migrateAuthorized(context:Context,db:LocalDatabase,legacy:ProfilePracticeStore,
        authority:ProtectedSessionAuthority,security:SecurityContext?):Boolean =
        migrate(context,db,legacy,authority,security,null)
    suspend fun migrateProfileAuthorized(context:Context,db:LocalDatabase,legacy:ProfilePracticeStore,profileId:String,
        authority:ProtectedSessionAuthority,security:SecurityContext?):Boolean =
        migrate(context,db,legacy,authority,security,profileId)
    private suspend fun migrate(context:Context,db:LocalDatabase,legacy:ProfilePracticeStore,
        authority:ProtectedSessionAuthority,security:SecurityContext?,profileId:String?):Boolean{
        val permitted={authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY&&
            (profileId==null||security?.profileId==profileId)}
        if(!permitted())return false
        try{
            db.withTransaction{
                check(permitted())
                AdventureProgress.migrateLegacy(context,db,permitted,profileId)
                val repository=ProfilePracticeRepository(db,legacy)
                if(profileId==null)repository.migrateAll(permitted)else repository.read(profileId,permitted)
                check(permitted())
            }
            return permitted()
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(e:Exception){if(!permitted())return false;throw e}
    }
}
