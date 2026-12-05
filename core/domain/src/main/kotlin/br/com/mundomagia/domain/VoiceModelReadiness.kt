package br.com.mundomagia.domain

/** Capability is distinct from installation. Online-only and generic pt are not pt-BR. */
enum class VoiceModelState { INSTALLED, PENDING, AVAILABLE, UNCONFIRMED }

object VoiceModelReadiness {
    private fun hasBrazilianPortuguese(tags:List<String>)=tags.any {
        it.equals("pt-BR",ignoreCase=true)
    }
    fun classify(installed:List<String>,pending:List<String>,available:List<String>):VoiceModelState =
        when {
            hasBrazilianPortuguese(installed)->VoiceModelState.INSTALLED
            hasBrazilianPortuguese(pending)->VoiceModelState.PENDING
            hasBrazilianPortuguese(available)->VoiceModelState.AVAILABLE
            else->VoiceModelState.UNCONFIRMED
        }
}
