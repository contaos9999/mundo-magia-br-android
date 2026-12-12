package br.com.mundomagia.app

import androidx.room.withTransaction
import br.com.mundomagia.domain.*
import java.util.UUID

internal data class DuelRankings(
    val confirmed: List<Pair<String, Int>>,
    val archived: List<Pair<String, Int>>,
)

/** Derive scores from completed local matches; no API accepts a score or arbitrary outcome. */
internal object DuelResultStore{
    suspend fun record(db:LocalDatabase,game:VirtualDuel,profile:String,completedAt:Long,active:()->Boolean):Boolean{
        if(!active()||completedAt<0||runCatching{UUID.fromString(game.matchId).toString()!=game.matchId}.getOrDefault(true))return false
        val state=game.state
        val outcome=state.outcome?:return false
        if(state.first.id!=profile||state.turn !in 1..20)return false
        return db.withTransaction{
            val dao=db.dao()
            val profiles=dao.profiles().map{it.id}.toSet()
            if(!active()||profile !in profiles||(state.second.id!="virtual-bot"&&state.second.id !in profiles)||
                dao.allDuels().any{it.matchId==game.matchId})return@withTransaction false
            dao.recordDuel(DuelResultRow(game.matchId,state.first.id,state.second.id,outcome.name,completedAt,confirmedLocally=true))
            check(active())
            true
        }
    }
    suspend fun rankings(db: LocalDatabase): DuelRankings = db.withTransaction {
        val (confirmed, archived) = db.dao().allDuels().partition { it.confirmedLocally }
        fun scores(rows: List<DuelResultRow>) = FamilyRanking.scores(rows.map {
            CompletedDuel(it.matchId, it.firstId, it.secondId, DuelOutcome.valueOf(it.outcome))
        })
        DuelRankings(scores(confirmed), scores(archived))
    }
}
