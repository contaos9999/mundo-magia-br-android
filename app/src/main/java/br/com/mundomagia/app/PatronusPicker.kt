package br.com.mundomagia.app

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.PatronusAnimal

/** The animal that comes out of the wand in Expecto Patronum. It is saved with one touch and can change at any time. */
@Composable
internal fun PatronusPicker(chosen: PatronusAnimal?, enabled: Boolean, onChoose: (PatronusAnimal) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    MMBRSectionCard("Meu Patrono") {
        if (chosen != null) {
            SpellScenePicture(PatronusAnimal.artwork(PatronusAnimal.SPELL, chosen), Modifier.fillMaxWidth().aspectRatio(1f))
            MagicGuidance("Seu Patrono é: ${chosen.title}.")
        } else MagicGuidance("Escolha o animal que vai proteger você.")
        if (choosing) PictureGrid(PatronusAnimal.entries) { animal ->
            PictureCard(animal.title, { choosing = false; onChoose(animal) }, enabled, highlighted = animal == chosen, chosen = animal == chosen) {
                SpellScenePicture(PatronusAnimal.artwork(PatronusAnimal.SPELL, animal), Modifier.fillMaxWidth().aspectRatio(1f))
            }
        }
        Button({ choosing = !choosing }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled, shape = MMBRControlShape, colors = mmbrPrimaryColors()) {
            Text(if (choosing) "Deixar como está" else if (chosen == null) "Escolher meu Patrono" else "Trocar meu Patrono")
        }
        MagicGuidance("Ele aparece quando você faz o feitiço Expecto Patronum. Troque quando quiser.")
    }
}
