package br.com.mundomagia.domain

enum class PracticeModality { TOUCH, VOICE, COMBINED }
data class ProfilePracticePreferences(val modality:PracticeModality=PracticeModality.COMBINED,val sensitivity:Sensitivity=Sensitivity.STANDARD){
    /** A profile can be stricter, but never lower either the global or learned threshold. */
    fun threshold(global:LocalPreferences,model:ThresholdModel):Double =
        maxOf(global.sensitivity.minConfidence,sensitivity.minConfidence,model.threshold)
}
object ProfilePracticeSchema{
    const val VERSION=1
    fun decode(version:Int?,mode:String?,sensitivity:String?):ProfilePracticePreferences{
        if(version==null){require(mode==null&&sensitivity==null);return ProfilePracticePreferences()}
        require(version==VERSION)
        return ProfilePracticePreferences(PracticeModality.valueOf(requireNotNull(mode)),Sensitivity.valueOf(requireNotNull(sensitivity)))
    }
}
