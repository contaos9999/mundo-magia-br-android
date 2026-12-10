package br.com.mundomagia.domain

/** Original screen-training sequences, separate from physical protocol and personal models. */
object CatalogueGuides {
    const val version=1
    fun deliver(id:String):SpellCatalogDelivery?=SpellBook.byId(id)?.let{spell->entries[id]?.let{SpellCatalogDelivery(spell,it.toList())}}
    val entries:Map<String,List<LabGesture>> = linkedMapOf(
        "lumos" to listOf(LabGesture.UP),
        "nox" to listOf(LabGesture.DOWN),
        "accio" to listOf(LabGesture.RIGHT),
        "alohomora" to listOf(LabGesture.UP, LabGesture.UP, LabGesture.UP),
        "wingardium_leviosa" to listOf(LabGesture.UP, LabGesture.UP, LabGesture.DOWN),
        "expecto_patronum" to listOf(LabGesture.UP, LabGesture.UP, LabGesture.RIGHT),
        "aguamenti" to listOf(LabGesture.UP, LabGesture.UP, LabGesture.LEFT),
        "ascendio" to listOf(LabGesture.UP, LabGesture.UP, LabGesture.CIRCLE),
        "avis" to listOf(LabGesture.UP, LabGesture.UP, LabGesture.ZIGZAG),
        "aparecium" to listOf(LabGesture.UP, LabGesture.DOWN, LabGesture.UP),
        "arresto_momentum" to listOf(LabGesture.UP, LabGesture.DOWN, LabGesture.DOWN),
        "bombarda" to listOf(LabGesture.UP, LabGesture.DOWN, LabGesture.RIGHT),
        "brackium_emendo" to listOf(LabGesture.UP, LabGesture.DOWN, LabGesture.LEFT),
        "cistem_aperio" to listOf(LabGesture.UP, LabGesture.DOWN, LabGesture.CIRCLE),
        "colloportus" to listOf(LabGesture.UP, LabGesture.DOWN, LabGesture.ZIGZAG),
        "confundo" to listOf(LabGesture.UP, LabGesture.RIGHT, LabGesture.UP),
        "confringo" to listOf(LabGesture.UP, LabGesture.RIGHT, LabGesture.DOWN),
        "defodio" to listOf(LabGesture.UP, LabGesture.RIGHT, LabGesture.RIGHT),
        "deletrius" to listOf(LabGesture.UP, LabGesture.RIGHT, LabGesture.LEFT),
        "densaugeo" to listOf(LabGesture.UP, LabGesture.RIGHT, LabGesture.CIRCLE),
        "depulso" to listOf(LabGesture.LEFT),
        "descendo" to listOf(LabGesture.UP, LabGesture.RIGHT, LabGesture.ZIGZAG),
        "diffindo" to listOf(LabGesture.UP, LabGesture.LEFT, LabGesture.UP),
        "dissendium" to listOf(LabGesture.UP, LabGesture.LEFT, LabGesture.DOWN),
        "duro" to listOf(LabGesture.UP, LabGesture.LEFT, LabGesture.RIGHT),
        "engorgio" to listOf(LabGesture.UP, LabGesture.LEFT, LabGesture.LEFT),
        "episkey" to listOf(LabGesture.UP, LabGesture.LEFT, LabGesture.CIRCLE),
        "erecto" to listOf(LabGesture.UP, LabGesture.LEFT, LabGesture.ZIGZAG),
        "evanesco" to listOf(LabGesture.UP, LabGesture.CIRCLE, LabGesture.UP),
        "expelliarmus" to listOf(LabGesture.UP, LabGesture.CIRCLE, LabGesture.DOWN),
        "expulso" to listOf(LabGesture.UP, LabGesture.CIRCLE, LabGesture.RIGHT),
        "ferula" to listOf(LabGesture.UP, LabGesture.CIRCLE, LabGesture.LEFT),
        "finite_incantatem" to listOf(LabGesture.UP, LabGesture.CIRCLE, LabGesture.CIRCLE),
        "flagrate" to listOf(LabGesture.UP, LabGesture.CIRCLE, LabGesture.ZIGZAG),
        "furnunculus" to listOf(LabGesture.UP, LabGesture.ZIGZAG, LabGesture.UP),
        "geminio" to listOf(LabGesture.UP, LabGesture.ZIGZAG, LabGesture.DOWN),
        "glisseo" to listOf(LabGesture.UP, LabGesture.ZIGZAG, LabGesture.RIGHT),
        "homenum_revelio" to listOf(LabGesture.UP, LabGesture.ZIGZAG, LabGesture.LEFT),
        "immobulus" to listOf(LabGesture.UP, LabGesture.ZIGZAG, LabGesture.CIRCLE),
        "impedimenta" to listOf(LabGesture.UP, LabGesture.ZIGZAG, LabGesture.ZIGZAG),
        "impervius" to listOf(LabGesture.DOWN, LabGesture.UP, LabGesture.UP),
        "incendio" to listOf(LabGesture.DOWN, LabGesture.UP, LabGesture.DOWN),
        "locomotor" to listOf(LabGesture.DOWN, LabGesture.UP, LabGesture.RIGHT),
        "muffliato" to listOf(LabGesture.DOWN, LabGesture.UP, LabGesture.LEFT),
        "obliviate" to listOf(LabGesture.DOWN, LabGesture.UP, LabGesture.CIRCLE),
        "obscuro" to listOf(LabGesture.DOWN, LabGesture.UP, LabGesture.ZIGZAG),
        "oppugno" to listOf(LabGesture.DOWN, LabGesture.DOWN, LabGesture.UP),
        "orchideous" to listOf(LabGesture.DOWN, LabGesture.DOWN, LabGesture.DOWN),
        "petrificus_totalus" to listOf(LabGesture.DOWN, LabGesture.DOWN, LabGesture.RIGHT),
        "protego" to listOf(LabGesture.CIRCLE),
        "reducio" to listOf(LabGesture.DOWN, LabGesture.DOWN, LabGesture.LEFT),
        "reparo" to listOf(LabGesture.ZIGZAG)
    )
    init {
        require(entries.keys==SpellBook.entries.map{it.id}.toSet())
        require(entries.values.distinct().size==entries.size)
        require(entries.values.all{it.size==1||it.size==3})
        require(TrainingGestureMap.entries.all{(gesture,spell)->entries[spell]==listOf(gesture)})
    }
}
enum class CatalogueInput { TRACE, STEP_CHOICE }
enum class CataloguePracticeResult { STEP_ACCEPTED, COMPLETED, RETRY, CLOSED }
class CataloguePractice internal constructor(val spellId:String, private val profileId:String,
    private val started:Long,val input:CatalogueInput,
    private val recognize:(GestureTrace,MotionCalibration?,Long,Double)->Candidate?){
    constructor(spellId:String,profileId:String,started:Long,input:CatalogueInput=CatalogueInput.TRACE):
        this(spellId,profileId,started,input,TrajectoryRecognizer::recognize)
    companion object{
        fun open(delivery:SpellCatalogDelivery?,expectedId:String,profileId:String,started:Long,input:CatalogueInput):CataloguePractice?{
            if(delivery?.compatible(expectedId)!=true||profileId.isBlank()||started<0)return null
            return CataloguePractice(delivery.spell.id,profileId,started,input)
        }
    }
    val attemptId=java.util.UUID.randomUUID().toString()
    val steps=CatalogueGuides.entries.getValue(spellId)
    init{require(profileId.isNotBlank()&&started>=0)}
    var completedSteps=0;private set
    private var closed=false
    private var lastAcceptedAt:Long?=null
    val expected get()=steps.getOrNull(completedSteps)
    fun cancel(){closed=true}
    private fun advance(now:Long):CataloguePracticeResult{
        completedSteps++;lastAcceptedAt=now
        if(completedSteps==steps.size){cancel();return CataloguePracticeResult.COMPLETED}
        return CataloguePracticeResult.STEP_ACCEPTED
    }
    /** Accessible rehearsal is an explicit choice, not a gesture recognition result. */
    fun choose(gesture:LabGesture,profile:String,now:Long):CataloguePracticeResult{
        if(closed||now<started||now-started>=60000){cancel();return CataloguePracticeResult.CLOSED}
        if(input!=CatalogueInput.STEP_CHOICE||profile!=profileId||gesture!=expected||lastAcceptedAt?.let{now<=it}==true)return CataloguePracticeResult.RETRY
        return advance(now)
    }
    /** Only a fully recognized trace sequence may contribute gesture practice rows. */
    fun completedTrace(profile:String):List<LabGesture>? =
        steps.toList().takeIf { closed && input==CatalogueInput.TRACE && profile==profileId && completedSteps==steps.size }

    fun submit(trace:GestureTrace,now:Long,confidence:Double,
        calibration:MotionCalibration?=MotionCalibrator.calibrate(profileId,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))):CataloguePracticeResult{
        if(closed||now<started||now-started>=60000){cancel();return CataloguePracticeResult.CLOSED}
        if(input!=CatalogueInput.TRACE||trace.profile!=profileId||trace.source!=Source.SIMULATED||trace.points.isEmpty()||
            trace.points.first().t<started||lastAcceptedAt?.let{trace.points.first().t<=it}==true)return CataloguePracticeResult.RETRY
        // The producer and consumer both validate the calibration. The
        // internal seam permits adversarial contract tests, never public injection.
        if(calibration==null||!calibration.valid()||calibration.profile!=trace.profile||
            calibration.source!=trace.source)return CataloguePracticeResult.RETRY
        val target=expected?:return CataloguePracticeResult.RETRY
        val candidate=recognize(trace,calibration,now,confidence)
        if(candidate?.matches(target,confidence)!=true)return CataloguePracticeResult.RETRY
        return advance(now)
    }
}
