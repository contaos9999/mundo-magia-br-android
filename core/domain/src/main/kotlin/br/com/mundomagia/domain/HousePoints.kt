package br.com.mundomagia.domain

/** What one wizard did, already limited by day where repeating is possible. Nothing here is typed or sent: it is counted from the saved records. */
data class HouseFacts(val practices: Int, val duels: Int, val wonDuels: Int, val endings: Int, val missions: Int) {
    init { require(listOf(practices, duels, wonDuels, endings, missions).all { it >= 0 } && wonDuels <= duels) }
}

/** One way of winning points for the house. */
enum class HouseDeed(val points: Int, val title: String, val line: String) {
    ENDING(15, "Finais de aventuras", "Cada final novo que você descobre"),
    MISSION(25, "Missões do dia", "Uma missão nova todos os dias"),
    LESSON(10, "Aulas", "Cada aula concluída no castelo"),
    GAME(10, "Minijogos", "Cada troféu dos minijogos"),
    MEDAL(20, "Medalhas", "Cada medalha da coruja Aurora"),
    PRACTICE(1, "Treinos certos", "Cada movimento certo, até 10 por dia"),
    DUEL(3, "Duelos", "Cada duelo terminado, até 3 por dia"),
    WIN(5, "Duelos vencidos", "Cada vitória, até 3 por dia"),
}

/** A record of something that no other saved row proves. [day] is the local day of the phone. */
data class DeedRecord(val deed: String, val day: Long) {
    init { require(day >= 0 && valid(deed, day)) }

    companion object {
        private val ending = Regex("story:([a-z-]+):(end|end_alt)")
        fun ending(story: String, node: String, day: Long) = DeedRecord("story:$story:$node", day)
        fun mission(day: Long) = DeedRecord("mission:$day", day)
        private fun valid(deed: String, day: Long): Boolean {
            val story = ending.matchEntire(deed) ?: return deed == "mission:$day"
            return AdventureBook.stories.any { it.id == story.groupValues[1] }
        }
    }
}

object HousePoints {
    const val PRACTICES_A_DAY = 10
    const val DUELS_A_DAY = 3
    /** Stones that fill the hourglass once; after that it turns and starts again. */
    const val GLASS = 500

    fun ledger(facts: HouseFacts, companion: CompanionFacts): Map<HouseDeed, Int> {
        val reward = CompanionRewards.evaluate(companion)
        return HouseDeed.entries.associateWith {
            it.points * when (it) {
                HouseDeed.ENDING -> facts.endings
                HouseDeed.MISSION -> facts.missions
                HouseDeed.LESSON -> companion.completedLessons
                HouseDeed.GAME -> companion.completedGames
                HouseDeed.MEDAL -> (reward.medals + reward.archivedMedals).distinctBy { medal -> medal.id }.size
                HouseDeed.PRACTICE -> facts.practices
                HouseDeed.DUEL -> facts.duels
                HouseDeed.WIN -> facts.wonDuels
            }
        }
    }
    fun total(facts: HouseFacts, companion: CompanionFacts) = ledger(facts, companion).values.sum()

    /** How full the glass is (0..1) and how many times it was already turned. An exact multiple shows the glass full. */
    fun glass(total: Int): Pair<Float, Int> {
        if (total <= 0) return 0f to 0
        val turned = (total - 1) / GLASS
        return (total - turned * GLASS) / GLASS.toFloat() to turned
    }
}
