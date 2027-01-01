package br.com.mundomagia.domain

/** Versioned, local-only, derived rewards. No mutable points balance or external account. */
data class CompanionFacts(
    val acceptedPractices:Int,val completedLessons:Int,val completedAdventures:Int,
    val completedGames:Int,val completedDuels:Int,val wins:Int,
    val archivedDuels:Int=0,val archivedWins:Int=0,
){
    init{
        require(acceptedPractices>=0&&completedLessons in 0..SchoolBook.allLessons.size&&
            completedAdventures in 0..AdventureBook.stories.size&&completedGames in 0..MiniGameKind.entries.size&&
            completedDuels>=0&&wins in 0..completedDuels&&archivedDuels>=0&&archivedWins in 0..archivedDuels)
    }
}
data class LocalMedal(val id:String,val title:String,val description:String)
data class CompanionProgress(
    val version:Int,val level:Int,val stage:String,val message:String,val medals:List<LocalMedal>,
    val archivedMedals:List<LocalMedal> = emptyList(),
)
object CompanionRewards{
    const val rulesVersion=1
    val catalog=listOf(
        LocalMedal("practice.first","Primeiro traço","Concluir um treino aceito."),
        LocalMedal("practice.ten","Aprendiz dedicado","Concluir dez treinos aceitos."),
        LocalMedal("school.first","Primeira lição","Concluir uma lição."),
        LocalMedal("school.all","Guardião da escola","Concluir todas as lições."),
        LocalMedal("adventure.first","Explorador","Concluir uma aventura."),
        LocalMedal("adventure.all","Cartógrafo mágico","Concluir quatro aventuras."),
        LocalMedal("adventure.legend","Lenda do castelo","Concluir todas as aventuras."),
        LocalMedal("game.first","Mente curiosa","Concluir um jogo."),
        LocalMedal("game.all","Mestre dos desafios","Concluir os três jogos."),
        LocalMedal("duel.first","Desafiante respeitoso","Concluir um duelo virtual."),
        LocalMedal("duel.win","Protetor da arena","Vencer um duelo virtual.")
    )
    fun evaluate(f:CompanionFacts):CompanionProgress{
        val unlocked=listOf(f.acceptedPractices>=1,f.acceptedPractices>=10,f.completedLessons>=1,
            f.completedLessons==SchoolBook.allLessons.size,f.completedAdventures>=1,
            f.completedAdventures>=4,f.completedAdventures==AdventureBook.stories.size,f.completedGames>=1,
            f.completedGames==MiniGameKind.entries.size,f.completedDuels>=1,f.wins>=1)
        val medals=catalog.filterIndexed{i,_->unlocked[i]}
        val archivedMedals = catalog.filter { medal ->
            when (medal.id) {
                "duel.first" -> f.archivedDuels > 0 && f.completedDuels == 0
                "duel.win" -> f.archivedWins > 0 && f.wins == 0
                else -> false
            }
        }
        val level=1+(medals.size+archivedMedals.size)/2
        val (stage,message)=when(level){
            1->"Filhote curioso" to "Aurora está pronta para aprender com você."
            2->"Companheira aprendiz" to "Aurora abriu suas primeiras asas. Continue praticando no seu ritmo."
            3->"Exploradora" to "Aurora ganhou coragem para descobrir novos caminhos."
            4->"Guardiã da biblioteca" to "Aurora reconhece seu esforço em várias atividades."
            5->"Guardiã das estrelas" to "Aurora celebra seus avanços. Você pode revisar as missões quando quiser."
            else->"Mestra dos caminhos" to "Aurora concluiu esta jornada com você."
        }
        return CompanionProgress(rulesVersion,level,stage,message,medals,archivedMedals)
    }
}
