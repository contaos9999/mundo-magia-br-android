package br.com.mundomagia.domain

enum class MissionKind { STORY, PRACTICE, DUEL, LESSON }

/** What was done today, counted from the saved records. */
data class MissionDay(val practices: Int, val duels: Int, val lessons: Int, val lessonsLeft: Int, val stories: Set<String> = emptySet())

/** One short mission for each day, the same for everybody on that day. Missing a day costs nothing. */
data class DailyMission(val day: Long, val kind: MissionKind, val story: AdventureStory? = null) {
    val goal get() = if (kind == MissionKind.PRACTICE) PRACTICES else 1
    val title get() = when (kind) {
        MissionKind.STORY -> "Uma aventura espera por você"
        MissionKind.PRACTICE -> "A varinha quer treinar"
        MissionKind.DUEL -> "Um rival chamou você"
        MissionKind.LESSON -> "Hoje tem aula no castelo"
    }
    val text get() = when (kind) {
        MissionKind.STORY -> "Viva a história \"" + story!!.title + "\" até o fim. Vale repetir e descobrir outro final."
        MissionKind.PRACTICE -> "Acerte $PRACTICES movimentos na sala de treinamento. Pode ser com a varinha ou com o dedo."
        MissionKind.DUEL -> "Termine um duelo de treinamento. Ganhar ou perder, os dois valem."
        MissionKind.LESSON -> "Abra o mapa da escola e conclua uma aula nova."
    }
    fun done(today: MissionDay) = when (kind) {
        MissionKind.STORY -> if (story!!.id in today.stories) 1 else 0
        MissionKind.PRACTICE -> today.practices
        MissionKind.DUEL -> today.duels
        MissionKind.LESSON -> today.lessons
    }.coerceAtMost(goal)

    companion object {
        const val PRACTICES = 3
        private val week = listOf(MissionKind.STORY, MissionKind.PRACTICE, MissionKind.DUEL, MissionKind.STORY, MissionKind.LESSON)

        /** Whoever already finished every lesson trains instead of waiting for a lesson that does not exist. */
        fun of(day: Long, today: MissionDay): DailyMission {
            require(day >= 0)
            val kind = week[(day % week.size).toInt()].let { if (it == MissionKind.LESSON && today.lessons == 0 && today.lessonsLeft == 0) MissionKind.PRACTICE else it }
            return DailyMission(day, kind, if (kind == MissionKind.STORY) AdventureBook.stories[(day * 7 % AdventureBook.stories.size).toInt()] else null)
        }
    }
}
