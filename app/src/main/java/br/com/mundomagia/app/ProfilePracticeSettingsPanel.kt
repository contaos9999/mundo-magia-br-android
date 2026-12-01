package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

@Composable internal fun ProfilePracticeSettingsPanel(value:ProfilePracticePreferences?,busy:Boolean,onChange:(ProfilePracticePreferences)->Unit,status:String){
    AccessibleSectionTitle("Preferências de treino deste perfil",large=false)
    if(value!=null){
        Text("Modalidade preferida para treino virtual")
        for(mode in PracticeModality.entries)FilterChip(
            selected=value.modality==mode,enabled=!busy,onClick={onChange(value.copy(modality=mode))},
            label={Text(when(mode){PracticeModality.TOUCH->"Toque";PracticeModality.VOICE->"Voz";PracticeModality.COMBINED->"Voz e toque"})})
        Text("Sensibilidade mínima do perfil (não reduz a global ou adaptativa)")
        for(s in Sensitivity.entries)FilterChip(selected=value.sensitivity==s,enabled=!busy,onClick={onChange(value.copy(sensitivity=s))},
            label={Text(when(s){Sensitivity.STANDARD->"Padrão";Sensitivity.STRICT->"Rigorosa";Sensitivity.VERY_STRICT->"Muito rigorosa"})})
    }
    Text(status)
    Text("Configuração local; não vincula varinha, não autoriza automação e não faz parte do backup atual.")
}
