package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*

/** Two levels of the same practice: one movement at a time, then whole spells. */
@Composable internal fun GestureTrainingPanel(
    profile: ProfileRow,
    stopEpoch: Int,
    onStopAll: () -> Unit,
    minConfidence: Double,
    authority: ProtectedSessionAuthority,
    speech: LocalSpeechLab?=null,
    movements: @Composable () -> Unit,
) {
    var spells by rememberSaveable(profile.id) { mutableStateOf(false) }
    // With a large letter the longer name gets more room, so its number stays on the same line.
    val largeLetter = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf(false to "1. Movimentos",true to "2. Feitiços").forEach { (level,label) ->
            FilterChip(spells==level,{if(spells!=level){onStopAll();spells=level}},label={Text(label,Modifier.fillMaxWidth(),textAlign=androidx.compose.ui.text.style.TextAlign.Center)},
                modifier=Modifier.weight(if(largeLetter&&!level)1.3f else 1f).heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrChoiceColors())
        }
    }
    if(!spells){movements();return}
    var recognized by remember(profile.id) { mutableStateOf<String?>(null) }
    AccessibleSectionTitle("Magia com o dedo",large=false)
    MagicStepGuide("touch-gestures",touchGestureSteps)
    VirtualSpellInputPanel(profile.id, "gesture-rehearsal", CatalogueGuides.entries.keys, true,
        stopEpoch, onStopAll, minConfidence, authority, speech) { id, _ -> recognized=id }
    recognized?.let(SpellBook::byId)?.let { spell -> ListenAndSpeakCard(spell,speech) }
    speech?.let{NoticeText(it.confirmationNotice,revision=it.confirmationRevision,persistent=true)}
}

/** The child speaks along with the recording. Nothing is recorded, so nothing is evaluated. */
@Composable private fun ListenAndSpeakCard(spell:SpellEntry,speech:LocalSpeechLab?) {
    MMBRSectionCard("Você fez "+spell.name+"!") {
        MagicGuidance("Agora ouça e fale junto: "+spell.name+".",details="Falar é opcional. O aplicativo não usa o microfone e não avalia a fala.")
        if(speech!=null)Button(enabled=speech.spellAudioEnabled&&!speech.gestureConfirmationBusy,
            onClick={speech.speakSpellReference(spell)},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),
            shape=MMBRControlShape,colors=mmbrPrimaryColors()) { Text("Ouvir "+spell.name) }
    }
}
