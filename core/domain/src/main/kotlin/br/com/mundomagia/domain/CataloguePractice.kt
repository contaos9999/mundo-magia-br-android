package br.com.mundomagia.domain

/** Original screen-training sequences, separate from physical protocol and personal models. */
object CatalogueGuides {
    const val version=2
    fun deliver(id:String):SpellCatalogDelivery?=SpellBook.byId(id)?.let{spell->entries[id]?.let{SpellCatalogDelivery(spell,it.toList())}}
    val entries:Map<String,List<LabGesture>> = CanonicalSpell62.records.associate{it.spell.id to it.steps}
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
        fun open(delivery:SpellCatalogDelivery?,expectedId:String,profileId:String,started:Long,input:CatalogueInput,
            audioContext:SecurityContext?=null,audioAuthority:ProtectedSessionAuthority?=null):CataloguePractice?{
            if(delivery?.compatible(expectedId)!=true||profileId.isBlank()||started<0||
                ((audioContext==null)!=(audioAuthority==null))||
                (audioContext!=null&&(audioContext.profileId!=profileId||
                    audioAuthority?.decisionForLocalContext(audioContext)!=PolicyDecision.LOCAL_ONLY)))return null
            return CataloguePractice(delivery.spell.id,profileId,started,input).also{
                it.audioContext=audioContext;it.audioAuthority=audioAuthority
            }
        }
    }
    val attemptId=java.util.UUID.randomUUID().toString()
    val steps=CatalogueGuides.entries.getValue(spellId)
    init{require(profileId.isNotBlank()&&started>=0)}
    var completedSteps=0;private set
    private var closed=false
    private var lastAcceptedAt:Long?=null
    private var audioContext:SecurityContext?=null
    private var audioAuthority:ProtectedSessionAuthority?=null
    private var audioReceiptIssued=false
    val expected get()=steps.getOrNull(completedSteps)
    fun cancel(){closed=true}
    private fun advance(now:Long):CataloguePracticeResult{
        completedSteps++;lastAcceptedAt=now
        if(completedSteps==steps.size){cancel();return CataloguePracticeResult.COMPLETED}
        return CataloguePracticeResult.STEP_ACCEPTED
    }
    /** Accessible rehearsal is an explicit choice, not a gesture recognition result. */
    fun choose(gesture:LabGesture,profile:String,now:Long):CataloguePracticeResult{
        if(closed||now<started||now-started>=GestureSpellSession.TOUCH_SESSION_MS){cancel();return CataloguePracticeResult.CLOSED}
        if(input!=CatalogueInput.STEP_CHOICE||profile!=profileId||gesture!=expected||lastAcceptedAt?.let{now<=it}==true)return CataloguePracticeResult.RETRY
        return advance(now)
    }
    /** Only a fully recognized trace sequence may contribute gesture practice rows. */
    fun completedTrace(profile:String):List<LabGesture>? =
        steps.toList().takeIf { closed && input==CatalogueInput.TRACE && profile==profileId && completedSteps==steps.size }

    /** Only the completed TRACE path can mint an audio receipt, bound to the opening context. */
    fun confirmedAudio(authority:ProtectedSessionAuthority,context:SecurityContext,now:Long):GestureAudioReceipt? =
        synchronized(authority) authorityLock@{
            if(audioAuthority!==authority||authority.decisionForLocalContext(context)!=PolicyDecision.LOCAL_ONLY)
                return@authorityLock null
            synchronized(this) practiceLock@{
                val accepted=lastAcceptedAt?:return@practiceLock null
                if(audioReceiptIssued||audioContext!=context||completedTrace(profileId)==null||
                    now<accepted||now-accepted>SpellAudioEventGate.MAX_AGE_MS)return@practiceLock null
                audioReceiptIssued=true
                GestureAudioReceipt(spellId,attemptId,accepted,context,authority,localRetryEligible=true)
            }
        }

    fun submit(trace:GestureTrace,now:Long,confidence:Double,
        calibration:MotionCalibration?=MotionCalibrator.calibrate(profileId,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))):CataloguePracticeResult{
        if(closed||now<started||now-started>=GestureSpellSession.TOUCH_SESSION_MS){cancel();return CataloguePracticeResult.CLOSED}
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
