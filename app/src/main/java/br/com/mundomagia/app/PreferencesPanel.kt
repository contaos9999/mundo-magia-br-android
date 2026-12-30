package br.com.mundomagia.app
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import br.com.mundomagia.domain.*

@Composable fun PreferencesPanel(value:LocalPreferences,enabled:Boolean,onChange:(LocalPreferences)->Unit,status:String,noticeRevision:Long=0L) {
    AccessibleSectionTitle("Configurações locais",large=true)
    MMBRSectionCard("Idioma, áudio e movimento") {
    Text("Idioma: Português (Brasil)")
    AccessibleCheckbox("Áudio geral",value.sound,enabled,{onChange(value.copy(sound=it))},Modifier.testTag("localPreferenceSound"))
    AccessibleCheckbox("Narrações e explicações",value.narrationSound,enabled&&value.sound,{onChange(value.copy(narrationSound=it))},Modifier.testTag("localPreferenceNarration"))
    AccessibleCheckbox("Sons e pronúncias dos feitiços",value.spellSound,enabled&&value.sound,{onChange(value.copy(spellSound=it))},Modifier.testTag("localPreferenceSpellAudio"))
    AccessibleCheckbox("Reduzir movimento: ocultar câmera e AR, manter experiências estáticas",value.reducedMotion,enabled,{onChange(value.copy(reducedMotion=it))},Modifier.testTag("localPreferenceReducedMotion"))
    }
    MMBRSectionCard("Reconhecimento gestual") {
    Text("Sensibilidade do reconhecimento experimental")
    Column(Modifier.selectableGroup()){
        for(option in Sensitivity.entries)AccessibleRadio(
            when(option){Sensitivity.STANDARD->"Padrão";Sensitivity.STRICT->"Mais rigorosa";Sensitivity.VERY_STRICT->"Muito rigorosa"},
            value.sensitivity==option,enabled,{onChange(value.copy(sensitivity=option))},
            Modifier.testTag("localPreferenceSensitivity-"+option.name))
    }
    }
    NoticeText(status,revision=noticeRevision,persistent=!enabled,style=MaterialTheme.typography.bodySmall)
    MagicGuidance("Deixe o aplicativo do seu jeito.",details="Estas preferências ajustam sua experiência. Ações físicas exigem autorização própria e os controles de segurança; as integrações ainda têm limitações.",style=MaterialTheme.typography.bodySmall)
}
