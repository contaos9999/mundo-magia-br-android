package br.com.mundomagia.app
import androidx.room.withTransaction
import br.com.mundomagia.domain.*

object MiniGameProgressRepository{
    private class StaleContext:IllegalStateException()
    private fun permits(profile:String,authority:ProtectedSessionAuthority,context:SecurityContext?)=
        context?.profileId==profile&&authority.decisionForLocalContext(context)==PolicyDecision.LOCAL_ONLY
    suspend fun loadAuthorized(db:LocalDatabase,profile:String,authority:ProtectedSessionAuthority,context:SecurityContext?):List<MiniGameProgressRow>?{
        if(!permits(profile,authority,context))return null
        return db.dao().miniGames(profile).takeIf{permits(profile,authority,context)}
    }
    suspend fun persistAuthorized(db:LocalDatabase,profile:String,kind:MiniGameKind,prior:MiniGameProgressRow?,state:MiniGameState,authority:ProtectedSessionAuthority,context:SecurityContext?):Boolean{
        if(!permits(profile,authority,context))return false
        return try{db.withTransaction{
            if(!permits(profile,authority,context))return@withTransaction false
            val saved=persist(db,profile,kind,prior,state)
            if(!permits(profile,authority,context))throw StaleContext()
            saved
        }}catch(_:StaleContext){false}
    }
    suspend fun persist(db:LocalDatabase,profileId:String,kind:MiniGameKind,prior:MiniGameProgressRow?,state:MiniGameState):Boolean=db.withTransaction{
        val dao=db.dao()
        val all=dao.miniGames(profileId)
        val current=all.singleOrNull{it.kind==kind.name}
        if(current!=prior||!MiniGame.unlocked(kind,all.associate{MiniGameKind.valueOf(it.kind) to it.rounds}))return@withTransaction false
        val old=current?.rounds?:0
        if(state.round !in old..minOf(3,old+1)||state.correct!=state.round||state.finished!=(state.round==3))return@withTransaction false
        if(current?.paused==true&&state.round!=old)return@withTransaction false
        dao.saveMiniGame(MiniGameProgressRow(profileId,kind.name,state.round,state.paused));true
    }
}
