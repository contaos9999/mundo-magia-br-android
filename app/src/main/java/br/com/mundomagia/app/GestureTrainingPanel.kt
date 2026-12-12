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
    var result by remember(profile.id) { mutableStateOf<String?>(null) }
    AccessibleSectionTitle("Bruxo avançado · magia não verbal")
    Text("Pratique as sequências do catálogo. A tela simula o gesto para treino local.")
    VirtualSpellInputPanel(profile.id, "gesture-rehearsal", CatalogueGuides.entries.keys, true,
        stopEpoch, onStopAll, minConfidence, authority, speech) { id, _ ->
        result=SpellBook.byId(id)?.name
    }
    result?.let { Text("Feitiço reconhecido no treino: " + it) }
    speech?.confirmationNotice?.takeIf{it.isNotEmpty()}?.let{Text(it)}
}
