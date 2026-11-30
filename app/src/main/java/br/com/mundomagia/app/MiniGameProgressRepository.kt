package br.com.mundomagia.app
import androidx.room.withTransaction
import br.com.mundomagia.domain.*

object MiniGameProgressRepository{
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
