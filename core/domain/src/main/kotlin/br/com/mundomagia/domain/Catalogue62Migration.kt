package br.com.mundomagia.domain

/** Catalogue-v3 projection is idempotent and never overwrites an old ID with a new one.
 * Retired favorites remain dormant historical rows, including in encrypted backups.
 */
object Catalogue62Migration {
    const val VERSION=3
    enum class State { ACTIVE, RETIRED, UNKNOWN }
    fun state(id:String):State=when{
        CanonicalSpell62.find(id)!=null->State.ACTIVE
        id in CanonicalSpell62.retiredIds->State.RETIRED
        else->State.UNKNOWN
    }
    fun activeIds(ids:Collection<String>):Set<String> = ids.filter{state(it)==State.ACTIVE}.toSet()
    fun validStoredId(id:String)=state(id)!=State.UNKNOWN
    val historicalIds:Set<String> = setOf(
        "lumos","nox","accio","alohomora","wingardium_leviosa","expecto_patronum","aguamenti","ascendio","arresto_momentum",
        "bombarda","cistem_aperio","confringo","depulso","descendo","diffindo","dissendium","engorgio","episkey",
        "expelliarmus","expulso","finite_incantatem","homenum_revelio","immobulus","impedimenta","incendio","muffliato",
        "obliviate","oppugno","petrificus_totalus","protego","reducio","reparo"
    )+CanonicalSpell62.retiredIds
    val historicalNames=historicalIds.map{it.replace('_',' ')}
    val retiredNames=CanonicalSpell62.retiredIds.map{it.replace('_',' ')}
}
