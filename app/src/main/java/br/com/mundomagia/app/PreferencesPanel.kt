package br.com.mundomagia.app
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import br.com.mundomagia.domain.*

@Composable fun PreferencesPanel(value:LocalPreferences,enabled:Boolean,onChange:(LocalPreferences)->Unit,status:String) {
    AccessibleSectionTitle("Configurações locais",large=true)
    Text("Idioma: Português (Brasil)")
    Row { Checkbox(checked=value.sound,enabled=enabled,onCheckedChange={onChange(value.copy(sound=it))},modifier=Modifier.testTag("localPreferenceSound"));Text("Som do simulador e narração local") }
    Row { Checkbox(checked=value.reducedMotion,enabled=enabled,onCheckedChange={onChange(value.copy(reducedMotion=it))},modifier=Modifier.testTag("localPreferenceReducedMotion"));Text("Reduzir movimento: ocultar câmera e AR, manter experiências estáticas") }
    Text("Sensibilidade do reconhecimento experimental")
    for(option in Sensitivity.entries) {
        Row {
            RadioButton(selected=value.sensitivity==option,enabled=enabled,onClick={onChange(value.copy(sensitivity=option))},modifier=Modifier.testTag("localPreferenceSensitivity-"+option.name))
            Text(when(option){Sensitivity.STANDARD->"Padrão";Sensitivity.STRICT->"Mais rigorosa";Sensitivity.VERY_STRICT->"Muito rigorosa"})
        }
    }
    Text(status,style=MaterialTheme.typography.bodySmall)
    Text("Configurações comuns não liberam ações físicas. PIN e políticas protegidas ainda em desenvolvimento.",style=MaterialTheme.typography.bodySmall)
}
