package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

@Composable internal fun ProfilePracticeSettingsPanel(value:ProfilePracticePreferences?,busy:Boolean,onChange:(ProfilePracticePreferences)->Unit,status:String,noticeRevision:Long=0L){
    AccessibleSectionTitle("Preferências de treino deste perfil",large=false)
    if(value!=null){
        AccessibleCheckbox("Som neste perfil (respeita os limites gerais)",value.sound,!busy,{onChange(value.copy(sound=it))})
        Text("Sensibilidade mínima do perfil (não reduz a global ou adaptativa)")
        MMBROptionGrid(Sensitivity.entries.toList()) { s -> FilterChip(selected=value.sensitivity==s,enabled=!busy,onClick={onChange(value.copy(sensitivity=s))},
            label={Text(when(s){Sensitivity.STANDARD->"Padrão";Sensitivity.STRICT->"Rigorosa";Sensitivity.VERY_STRICT->"Muito rigorosa"})}, shape = MMBRControlShape, colors = MMBRChoiceColors())
        }
    }
    NoticeText(status,revision=noticeRevision,persistent=busy||status=="Carregando preferências do perfil."||status=="Preferências do perfil carregadas.")
    if(value==null&&!busy&&status!="Carregando preferências do perfil.")MagicGuidance(status)
    MagicGuidance("Escolha como você quer treinar.",details="Configuração local; incluída no backup cifrado; não vincula varinha nem autoriza automação.")
}
