package br.com.mundomagia.domain

data class CompletedDuel(val matchId:String,val firstId:String,val secondId:String,val outcome:DuelOutcome)
object FamilyRanking {
    fun scores(matches:List<CompletedDuel>):List<Pair<String,Int>> {
        require(matches.map{it.matchId}.toSet().size==matches.size)
        val result=mutableMapOf<String,Int>()
        fun add(id:String,points:Int){if(id!="virtual-bot")result[id]=(result[id]?:0)+points}
        for(m in matches){
            require(m.matchId.isNotBlank()&&m.firstId.isNotBlank()&&m.secondId.isNotBlank()&&m.firstId!=m.secondId&&m.firstId!="virtual-bot")
            add(m.firstId,0);add(m.secondId,0)
            when(m.outcome){DuelOutcome.FIRST_WINS->add(m.firstId,3);DuelOutcome.SECOND_WINS->add(m.secondId,3);DuelOutcome.DRAW->{add(m.firstId,1);add(m.secondId,1)}}
        }
        return result.toList().sortedWith(compareByDescending<Pair<String,Int>>{it.second}.thenBy{it.first})
    }
}
data class PracticeObservation(val gesture:LabGesture,val accepted:Boolean)
data class PracticePlan(val gesture:LabGesture,val sampleCount:Int,val successes:Int,val rulesVersion:Int=1)
object AdaptiveCoach {
    // Deterministic personalized scheduling, not an adaptive physical classifier.
    fun recommend(observations:List<PracticeObservation>):PracticePlan {
        val stats=LabGesture.entries.map{g->
            val s=observations.filter{it.gesture==g}.take(30)
            PracticePlan(g,s.size,s.count{it.accepted})
        }
        return stats.minWith(compareBy<PracticePlan>{(it.successes+1.0)/(it.sampleCount+2.0)}.thenBy{it.sampleCount}.thenBy{it.gesture.ordinal})
    }
}
enum class QuestStage { ENTRY, CHOICE, BRIDGE, GARDEN, COMPLETE }
class BranchingQuest {
    var stage=QuestStage.ENTRY;private set
    var paused=false;private set
    fun pause(){paused=true}
    fun resume(){paused=false}
    fun advance(choice:String):Boolean {
        if(paused)return false
        val next=when(stage){
            QuestStage.ENTRY->if(choice=="start")QuestStage.CHOICE else null
            QuestStage.CHOICE->when(choice){"bridge"->QuestStage.BRIDGE;"garden"->QuestStage.GARDEN;else->null}
            QuestStage.BRIDGE->if(choice=="reparo")QuestStage.COMPLETE else null
            QuestStage.GARDEN->if(choice=="orchideous")QuestStage.COMPLETE else null
            QuestStage.COMPLETE->null
        }?:return false
        stage=next;return true
    }
}
