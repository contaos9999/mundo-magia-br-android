package br.com.mundomagia.domain

enum class TutorVerdict { RETRY, INCORRECT, ACCEPTED }
data class TutorFeedback(val verdict:TutorVerdict,val text:String)
data class TutorStudyPrompt(val lessonId: String, val text: String, val schemaVersion: Int = 1) {
    fun appliesTo(lesson: String): Boolean =
        schemaVersion == 1 && lessonId == lesson && text.isNotBlank() && text.length <= 500
}
object LocalTutor{
    fun schoolPrompt(lessonId: String): TutorStudyPrompt? =
        SchoolStudyContent.guidance(lessonId)?.let { TutorStudyPrompt(lessonId, it) }

    fun guidance(target:LabGesture)=when(target){
        LabGesture.UP->"Comece na parte de baixo e suba em linha reta."
        LabGesture.DOWN->"Comece no alto e desça em linha reta."
        LabGesture.LEFT->"Comece à direita e siga em linha reta para a esquerda."
        LabGesture.RIGHT->"Comece à esquerda e siga em linha reta para a direita."
        LabGesture.CIRCLE->"Contorne a guia em um círculo contínuo e volte ao ponto inicial."
        LabGesture.ZIGZAG->"Siga as mudanças de direção da guia em zigue-zague."
    }
    /** Consume local-only policy before giving an evaluation; no physical capability. */
    fun assessAuthorized(target:LabGesture,candidate:Candidate?,threshold:Double,narrating:Boolean,profile:String,
        authority:ProtectedSessionAuthority,context:SecurityContext?):TutorFeedback =
        if(context?.profileId!=profile)TutorFeedback(TutorVerdict.RETRY,"Contexto do treino indisponível. Selecione o perfil novamente.")
        else authority.localSimulation(context){assess(target,candidate,threshold,narrating)}
            ?:TutorFeedback(TutorVerdict.RETRY,"Contexto do treino indisponível. Selecione o perfil novamente.")

    /** Only gives a local text evaluation, never a SpellConfirmed, EffectIntent or command. */
    fun assess(target:LabGesture,candidate:Candidate?,threshold:Double,narrating:Boolean):TutorFeedback{
        if(narrating)return TutorFeedback(TutorVerdict.RETRY,"Aguarde o fim da explicação e tente novamente. "+guidance(target))
        if(candidate==null||!candidate.hasSupportedSchema()||!threshold.isFinite()||threshold !in .85..1.0||candidate.confidence !in threshold..1.0||
            LabGesture.entries.none{it.id==candidate.spellId})return TutorFeedback(TutorVerdict.RETRY,"Traçado não avaliado com confiança suficiente. "+guidance(target))
        if(candidate.spellId!=target.id)return TutorFeedback(TutorVerdict.INCORRECT,"O traçado reconhecido não corresponde à guia escolhida. "+guidance(target))
        return TutorFeedback(TutorVerdict.ACCEPTED,"Traçado de treino reconhecido. "+guidance(target))
    }
}
