package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.SpellBook

@Composable fun LocalSpeechPanel(lab: LocalSpeechLab) {
    val reference = checkNotNull(SpellBook.byId("lumos"))
    AccessibleSectionTitle("Pronúncia e narração", large = true)
    Text("Ouça uma referência em português brasileiro. Você pode dizer o encantamento como preferir ou fazer magia sem falar.")
    Button(enabled = lab.ttsReady, onClick = { lab.speak(reference) }) { Text("Ouvir exemplo de Lumos") }
    OutlinedButton(onClick = lab::stop) { Text("Parar narração") }
    Text(lab.status)
}
