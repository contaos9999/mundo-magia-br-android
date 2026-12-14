package br.com.mundomagia.domain
/** Editorial mappings, not the official wand protocol. Only returns a training outcome. */
object TrainingGestureMap {
    val entries=mapOf(LabGesture.UP to "lumos",LabGesture.DOWN to "nox",LabGesture.LEFT to "depulso",LabGesture.RIGHT to "accio",LabGesture.CIRCLE to "protego",LabGesture.ZIGZAG to "reparo")
}
class MixedTrainingFusion(private val profile:String,private val session:String,private val started:Long,private val windowMs:Long=3000){
    init{require(profile.isNotBlank()&&session.isNotBlank()&&started>=0&&windowMs in 100..3000)}
    private var voice:RecognitionCandidate?=null
    private var motion:RecognitionCandidate?=null
    private var closed=false
    fun close(){closed=true;voice=null;motion=null}
    fun offer(c:RecognitionCandidate,now:Long,narration:Boolean):String?{
        if(closed||narration||now<started||now-started>=15000||c.profileId!=profile||c.sessionId!=session||c.timestamp !in started..now||now-c.timestamp>windowMs||c.confidence !in .85..1.0||c.spellId !in TrainingGestureMap.entries.values)return null
        if(c.modality==Modality.VOICE&&c.source==Source.REAL)voice=c
        else if(c.modality==Modality.MOTION&&c.source==Source.SIMULATED)motion=c else return null
        val a=voice?:return null;val b=motion?:return null
        if(a.spellId!=b.spellId||kotlin.math.abs(a.timestamp-b.timestamp)>windowMs||now-minOf(a.timestamp,b.timestamp)>windowMs){close();return null}
        close();return a.spellId
    }
}
