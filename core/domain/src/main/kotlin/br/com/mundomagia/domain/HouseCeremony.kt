package br.com.mundomagia.domain

/** One thing the goblet asks. Each answer belongs to one house. */
data class HouseQuestion(val text: String, val answers: List<HouseAnswer>)
data class HouseAnswer(val house: String, val text: String)

/** The ceremony listens to three answers and shows a house. It only suggests: who decides is the wizard. */
object HouseCeremony {
    val questions = listOf(
        HouseQuestion("O que você mais gosta de fazer?", listOf(
            HouseAnswer("gryffindor", "Correr e explorar"), HouseAnswer("ravenclaw", "Descobrir coisas novas"),
            HouseAnswer("hufflepuff", "Ajudar os amigos"), HouseAnswer("slytherin", "Inventar um plano"))),
        HouseQuestion("A porta está fechada. E agora?", listOf(
            HouseAnswer("hufflepuff", "Chamo um amigo"), HouseAnswer("slytherin", "Acho outro caminho"),
            HouseAnswer("gryffindor", "Abro com coragem"), HouseAnswer("ravenclaw", "Procuro uma pista"))),
        HouseQuestion("Qual luz você quer levar?", listOf(
            HouseAnswer("slytherin", "A luz da lua"), HouseAnswer("hufflepuff", "A luz do jardim"),
            HouseAnswer("ravenclaw", "A luz da estrela"), HouseAnswer("gryffindor", "A luz do farol"))),
    )

    /** The house named most times. When all are different, the last answer speaks louder. */
    fun house(answers: List<String>): String? {
        if (answers.size != questions.size || answers.withIndex().any { (i, id) -> questions[i].answers.none { it.house == id } }) return null
        val most = answers.groupingBy { it }.eachCount()
        return answers.last { most.getValue(it) == most.values.max() }
    }

    fun line(house: String) = when (house) {
        "gryffindor" -> "A casa de quem tem coragem."
        "hufflepuff" -> "A casa de quem cuida dos amigos."
        "ravenclaw" -> "A casa de quem ama descobrir."
        "slytherin" -> "A casa de quem não desiste do que quer."
        else -> ""
    }
}
