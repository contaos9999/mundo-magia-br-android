package br.com.mundomagia.app
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

@Composable internal fun ProfilePracticeSettingsPanel(value:ProfilePracticePreferences?,busy:Boolean,onChange:(ProfilePracticePreferences)->Unit,status:String,noticeRevision:Long=0L){
    AccessibleSectionTitle("Como você quer treinar?",large=false)
    if(value!=null){
        AccessibleCheckbox("Som ligado",value.sound,!busy,{onChange(value.copy(sound=it))})
        AccessibleSectionTitle("Nível",large=false)
        // A stricter level saved by an older version stays as it is until the player chooses again.
        val harder=value.sensitivity!=Sensitivity.STANDARD
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){ listOf(false,true).forEach { hard -> FilterChip(modifier=Modifier.weight(1f).heightIn(min=56.dp),selected=harder==hard,enabled=!busy,
            onClick={if(harder!=hard)onChange(value.copy(sensitivity=if(hard)Sensitivity.STRICT else Sensitivity.STANDARD))},
            label={Text(if(hard)"Mais desafiador" else "Mais fácil",Modifier.fillMaxWidth(),textAlign=androidx.compose.ui.text.style.TextAlign.Center)}, shape = MMBRControlShape, colors = mmbrChoiceColors())
        }}
        MagicGuidance(if(harder)"O desenho precisa ficar bem parecido com a linha dourada." else "O desenho pode ficar um pouco torto.",
            details="Vale só para este perfil e entra no backup. Se o som ou o nível geral do aplicativo for mais restrito, vale o geral.")
    }
    if(status!="Preferências do perfil carregadas.")NoticeText(status,revision=noticeRevision,persistent=busy||status=="Carregando preferências do perfil.")
    if(value==null&&!busy&&status!="Carregando preferências do perfil.")MagicGuidance(status)
}
