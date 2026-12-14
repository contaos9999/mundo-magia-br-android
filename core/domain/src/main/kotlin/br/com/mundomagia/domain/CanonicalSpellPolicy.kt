package br.com.mundomagia.domain

/** Explicit v1 presentation and execution classification, associated only by canonical ID.
 * It is not a grant and does not change the gesture or audio identity.
 */
enum class CanonicalSpellCategory { LIGHT, SUMMONING, MOVEMENT, PROTECTION, RESTORATION, ELEMENTAL, TRANSFORMATION, ACCESS, REVELATION, SIGNAL, DISRUPTION }
enum class CanonicalResidentialAction { NONE, LIGHT_ON, LIGHT_OFF, TV_ON }
data class CanonicalSpellPolicyRecord(
    val spellId:String,val category:CanonicalSpellCategory,
    val virtualEffectKey:String,val visualFeedback:String,
    val restrictedFiction:Boolean,val trainingAllowed:Boolean,
    val storyEffectAllowed:Boolean,val residentialAction:CanonicalResidentialAction,
)

object CanonicalSpellPolicy {
    const val VERSION=1
    private val categories=mapOf(
        "lumos" to CanonicalSpellCategory.LIGHT,
        "nox" to CanonicalSpellCategory.LIGHT,
        "lumos_maxima" to CanonicalSpellCategory.LIGHT,
        "lumos_solem" to CanonicalSpellCategory.LIGHT,
        "accio" to CanonicalSpellCategory.SUMMONING,
        "accio_dittany" to CanonicalSpellCategory.SUMMONING,
        "accio_firebolt" to CanonicalSpellCategory.SUMMONING,
        "accio_locket" to CanonicalSpellCategory.SUMMONING,
        "oppugno" to CanonicalSpellCategory.SUMMONING,
        "serpensortia" to CanonicalSpellCategory.SUMMONING,
        "wingardium_leviosa" to CanonicalSpellCategory.MOVEMENT,
        "ascendio" to CanonicalSpellCategory.MOVEMENT,
        "arresto_momentum" to CanonicalSpellCategory.MOVEMENT,
        "depulso" to CanonicalSpellCategory.MOVEMENT,
        "descendo" to CanonicalSpellCategory.MOVEMENT,
        "immobulus" to CanonicalSpellCategory.MOVEMENT,
        "impedimenta" to CanonicalSpellCategory.MOVEMENT,
        "flipendo" to CanonicalSpellCategory.MOVEMENT,
        "levicorpus" to CanonicalSpellCategory.MOVEMENT,
        "levioso" to CanonicalSpellCategory.MOVEMENT,
        "expecto_patronum" to CanonicalSpellCategory.PROTECTION,
        "protego" to CanonicalSpellCategory.PROTECTION,
        "protego_totalum" to CanonicalSpellCategory.PROTECTION,
        "repello_muggletum" to CanonicalSpellCategory.PROTECTION,
        "salvio_hexia" to CanonicalSpellCategory.PROTECTION,
        "episkey" to CanonicalSpellCategory.RESTORATION,
        "reparo" to CanonicalSpellCategory.RESTORATION,
        "oculus_reparo" to CanonicalSpellCategory.RESTORATION,
        "finite_incantatem" to CanonicalSpellCategory.RESTORATION,
        "finita" to CanonicalSpellCategory.RESTORATION,
        "aguamenti" to CanonicalSpellCategory.ELEMENTAL,
        "incendio" to CanonicalSpellCategory.ELEMENTAL,
        "glacius" to CanonicalSpellCategory.ELEMENTAL,
        "partis_temporus" to CanonicalSpellCategory.ELEMENTAL,
        "engorgio" to CanonicalSpellCategory.TRANSFORMATION,
        "reducio" to CanonicalSpellCategory.TRANSFORMATION,
        "alohomora" to CanonicalSpellCategory.ACCESS,
        "cistem_aperio" to CanonicalSpellCategory.ACCESS,
        "dissendium" to CanonicalSpellCategory.ACCESS,
        "homenum_revelio" to CanonicalSpellCategory.REVELATION,
        "revelio" to CanonicalSpellCategory.REVELATION,
        "periculum" to CanonicalSpellCategory.SIGNAL,
        "morsmorde" to CanonicalSpellCategory.SIGNAL,
        "bombarda" to CanonicalSpellCategory.DISRUPTION,
        "confringo" to CanonicalSpellCategory.DISRUPTION,
        "diffindo" to CanonicalSpellCategory.DISRUPTION,
        "expelliarmus" to CanonicalSpellCategory.DISRUPTION,
        "expulso" to CanonicalSpellCategory.DISRUPTION,
        "muffliato" to CanonicalSpellCategory.DISRUPTION,
        "obliviate" to CanonicalSpellCategory.DISRUPTION,
        "petrificus_totalus" to CanonicalSpellCategory.DISRUPTION,
        "arania_exumai" to CanonicalSpellCategory.DISRUPTION,
        "avada_kedavra" to CanonicalSpellCategory.DISRUPTION,
        "bombarda_maxima" to CanonicalSpellCategory.DISRUPTION,
        "confundus" to CanonicalSpellCategory.DISRUPTION,
        "crucio" to CanonicalSpellCategory.DISRUPTION,
        "imperio" to CanonicalSpellCategory.DISRUPTION,
        "incarcerous" to CanonicalSpellCategory.DISRUPTION,
        "reducto" to CanonicalSpellCategory.DISRUPTION,
        "rictusempra" to CanonicalSpellCategory.DISRUPTION,
        "sectumsempra" to CanonicalSpellCategory.DISRUPTION,
        "stupefy" to CanonicalSpellCategory.DISRUPTION
    )
    private val restricted=setOf("avada_kedavra","crucio","imperio","sectumsempra","reducto","bombarda_maxima","morsmorde","incarcerous","serpensortia")
    private val residential=mapOf(
        "lumos" to CanonicalResidentialAction.LIGHT_ON,
        "nox" to CanonicalResidentialAction.LIGHT_OFF,
        "accio" to CanonicalResidentialAction.TV_ON,
    )
    private val byId=CanonicalSpell62.records.associate { record ->
        val id=record.spell.id
        val dangerous=id in restricted
        id to CanonicalSpellPolicyRecord(
            id,categories.getValue(id),id,record.spell.meaning,dangerous,true,
            !dangerous,residential[id]?:CanonicalResidentialAction.NONE,
        )
    }
    init {
        require(categories.keys==byId.keys&&restricted.all{it in byId})
        require(residential.keys.all{it in byId&&it !in restricted})
        require(byId.values.map{it.virtualEffectKey}.distinct().size==CanonicalSpell62.SIZE)
    }
    fun find(id:String):CanonicalSpellPolicyRecord?=byId[id]
    val residentialIds:Set<String> get()=byId.values.filter{it.residentialAction!=CanonicalResidentialAction.NONE}.map{it.spellId}.toSet()
}
