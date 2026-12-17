package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

@Composable internal fun GestureTrainingPanel(
    profile: ProfileRow,
    stopEpoch: Int,
    onStopAll: () -> Unit,
    minConfidence: Double,
    authority: ProtectedSessionAuthority,
    speech: LocalSpeechLab?=null,
) {
    val resultNotice=remember(profile.id) { NoticeState<String?>(null) };var result by resultNotice
    AccessibleSectionTitle("Bruxo avançado · magia não verbal")
    MagicGuidance("Escolha um encantamento e pratique seus movimentos na tela. Este treino é virtual e não aciona equipamentos.")
    VirtualSpellInputPanel(profile.id, "gesture-rehearsal", CatalogueGuides.entries.keys, true,
        stopEpoch, onStopAll, minConfidence, authority, speech) { id, _ ->
        result=SpellBook.byId(id)?.name
    }
    result?.let { NoticeText("Feitiço reconhecido no treino: " + it,revision=resultNotice.revision) }
    speech?.let{NoticeText(it.confirmationNotice,revision=it.confirmationRevision)}
}
