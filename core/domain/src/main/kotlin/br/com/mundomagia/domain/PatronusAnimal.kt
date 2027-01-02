package br.com.mundomagia.domain

/** The animals a profile can choose for its Patronus. [id] is part of saved data and of file names: never rename one. */
enum class PatronusAnimal(val id: String, val title: String) {
    OTTER("lontra", "Lontra"),
    STAG("cervo", "Cervo"),
    TERRIER("terrier", "Terrier"),
    HARE("lebre", "Lebre"),
    FOX("raposa", "Raposa"),
    CAT("gato", "Gato"),
    PHOENIX("fenix", "Fênix"),
    DOE("corca", "Corça"),
    HORSE("cavalo", "Cavalo"),
    GOAT("cabra", "Cabra"),
    SWAN("cisne", "Cisne"),
    LYNX("lince", "Lince"),
    WEASEL("doninha", "Doninha"),
    BOAR("javali", "Javali");

    companion object {
        const val SPELL = "expecto_patronum"
        fun byId(id: String): PatronusAnimal = entries.single { it.id == id }
        /** The picture and the film of a spell: only the Patronus changes with the profile. Without a choice, the stag comes. */
        fun artwork(spellId: String, chosen: PatronusAnimal?): String = if (spellId == SPELL) spellId + "_" + (chosen ?: STAG).id else spellId
    }
}
