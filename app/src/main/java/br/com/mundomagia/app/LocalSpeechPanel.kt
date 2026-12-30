package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import br.com.mundomagia.domain.SpellBook

@Composable fun LocalSpeechPanel(lab: LocalSpeechLab) {
    val reference = checkNotNull(SpellBook.byId("lumos"))
    AccessibleSectionTitle("Pronúncia e narração", large = true)
    val scope=rememberCoroutineScope()
    var importing by remember{mutableStateOf(false)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&!importing){
            importing=true
            scope.launch{try{lab.importSpellLibrary(uri)}finally{importing=false}}
        }
    }
    MagicGuidance("Ouça os feitiços e fale junto.",details="A biblioteca privada aprovada fica no dispositivo. A voz do usuário é opcional.")
    MMBROptionGrid(listOf(0,1,2,3)) { action ->
        when(action) {
            0 -> { OutlinedButton(enabled=!importing,onClick={picker.launch(arrayOf("application/zip","application/octet-stream"))}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Importar biblioteca privada dos 62 feitiços")} }
            1 -> { Button(modifier=Modifier.testTag("localSpellRecording-lumos"), enabled = lab.spellAudioEnabled&&!importing, onClick = { lab.speakSpellReference(reference) }, shape = MMBRControlShape, colors = MMBRPrimaryColors()) { Text("Ouvir gravação individual de Lumos") } }
            2 -> { OutlinedButton(enabled=lab.ttsReady&&!importing,onClick={lab.speak(reference)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir explicação de Lumos")} }
            3 -> { OutlinedButton(onClick = lab::stop, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Parar narração") } }
            else -> Unit
        }
    }
    if(lab.silent)MagicGuidance("O som está desligado. Veja os desenhos e os textos.")
    NoticeText(lab.status,revision=lab.statusRevision,persistent=importing||lab.speaking)
    NoticeText(lab.confirmationNotice,revision=lab.confirmationRevision)
}
