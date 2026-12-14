package br.com.mundomagia.domain

/** The model's classifier is a diagnostic decision, NOT a calibrated probability or physical authorization. */
class PhysicalDiagnosticFusion(private val profile:String,private val connection:Long,private val modelVersion:Int,private val gesture:LabGesture,private val capturedAt:Long){
    init{require(profile.isNotBlank()&&connection>=0&&modelVersion>0&&capturedAt>=0)}
    private var used=false
    fun close(){used=true}
    fun confirm(candidate:RecognitionCandidate,profileNow:String,connectionNow:Long,modelNow:Int,now:Long,authorized:Boolean,narration:Boolean):String?{
        if(used)return null
        used=true
        if(!authorized||narration||profileNow!=profile||connectionNow!=connection||modelNow!=modelVersion||now<capturedAt||now-capturedAt>3000||
            candidate.profileId!=profile||candidate.sessionId!=sessionId||candidate.modality!=Modality.VOICE||candidate.source!=Source.REAL||
            candidate.timestamp !in capturedAt..now||candidate.confidence !in .85..1.0)return null
        return TrainingGestureMap.entries[gesture]?.takeIf{it==candidate.spellId}
    }
    val sessionId=java.util.UUID.randomUUID().toString()
}
