package br.com.mundomagia.domain

enum class PracticeModality { TOUCH, VOICE, COMBINED }
data class ProfilePracticePreferences(val modality:PracticeModality=PracticeModality.COMBINED,val sensitivity:Sensitivity=Sensitivity.STANDARD,val sound:Boolean=true){
    /** A profile can be stricter, but never lower either the global or learned threshold. */
    fun threshold(global:LocalPreferences,model:ThresholdModel):Double =
        maxOf(global.sensitivity.minConfidence,sensitivity.minConfidence,model.threshold)
}
object ProfilePracticeSchema{
    const val VERSION=2
    fun decode(version:Int?,mode:String?,sensitivity:String?,sound:Boolean?=null):ProfilePracticePreferences{
        if(version==null){require(mode==null&&sensitivity==null&&sound==null);return ProfilePracticePreferences()}
        require(version==1||version==VERSION)
        val allowed=if(version==1){require(sound==null||sound);true}else requireNotNull(sound)
        return ProfilePracticePreferences(PracticeModality.valueOf(requireNotNull(mode)),Sensitivity.valueOf(requireNotNull(sensitivity)),allowed)
    }
}

// A profile can silence audio but cannot override the global or parental policy.
object ProfileAudioPolicy{
    fun allows(globalAllowed:Boolean,activeProfile:String?,loadedProfile:String?,value:ProfilePracticePreferences?):Boolean =
        globalAllowed&&(activeProfile==null||(activeProfile==loadedProfile&&value?.sound==true))
}
