package br.com.mundomagia.app
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import br.com.mundomagia.domain.*

@Composable fun PreferencesPanel(value:LocalPreferences,enabled:Boolean,onChange:(LocalPreferences)->Unit,status:String,noticeRevision:Long=0L) {
    MagicGuidance("Deixe o aplicativo do seu jeito.",details="Estas preferências ajustam sua experiência. Ações físicas exigem autorização própria e os controles de segurança; as integrações ainda têm limitações.")
    Text("Idioma: Português (Brasil)")
    PreferenceBlock(Preview.SOUND,value.sound) {
        AccessibleCheckbox("Áudio geral",value.sound,enabled,{onChange(value.copy(sound=it))},Modifier.testTag("localPreferenceSound"))
    }
    PreferenceBlock(Preview.VOICE,value.sound&&value.narrationSound) {
        AccessibleCheckbox("Narrações e explicações",value.narrationSound,enabled&&value.sound,{onChange(value.copy(narrationSound=it))},Modifier.testTag("localPreferenceNarration"))
        if(value.sound&&value.narrationSound&&LocalMagicVoice.current!=null)Row(verticalAlignment=Alignment.CenterVertically){Text("Ouvir um exemplo",Modifier.weight(1f));ListenButton("Olá! Esta é a minha voz.")}
    }
    PreferenceBlock(Preview.SPELL,value.sound&&value.spellSound) {
        AccessibleCheckbox("Sons e pronúncias dos feitiços",value.spellSound,enabled&&value.sound,{onChange(value.copy(spellSound=it))},Modifier.testTag("localPreferenceSpellAudio"))
    }
    PreferenceBlock(Preview.MOTION,!value.reducedMotion) {
        AccessibleCheckbox("Menos movimento: as cenas ficam paradas e a câmera some",value.reducedMotion,enabled,{onChange(value.copy(reducedMotion=it))},Modifier.testTag("localPreferenceReducedMotion"))
    }
    MMBRSectionCard("Quanto o desenho precisa ser certinho?") {
    Column(Modifier.selectableGroup()){
        for(option in Sensitivity.entries)Row(verticalAlignment=Alignment.CenterVertically){
            Canvas(Modifier.size(84.dp).clearAndSetSemantics{}){sensitivityPreview(option)}
            AccessibleRadio(
            when(option){Sensitivity.STANDARD->"Padrão";Sensitivity.STRICT->"Mais rigorosa";Sensitivity.VERY_STRICT->"Muito rigorosa"},
            value.sensitivity==option,enabled,{onChange(value.copy(sensitivity=option))},
            Modifier.weight(1f).testTag("localPreferenceSensitivity-"+option.name))
        }
    }
    }
    NoticeText(status,revision=noticeRevision,persistent=!enabled,style=MaterialTheme.typography.bodySmall)
}

private enum class Preview{SOUND,VOICE,SPELL,MOTION}

/** Each option shows at once how the app will be with it. */
@Composable private fun PreferenceBlock(what:Preview,on:Boolean,content:@Composable ()->Unit){
    val phase=scenePhase(on&&(what!=Preview.MOTION||LocalMagicMotion.current),2_400,still=.25f)
    MMBRSectionCard(null){Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(10.dp),Alignment.CenterVertically){
        Canvas(Modifier.size(64.dp).clearAndSetSemantics{}){
            // Asleep, the object loses its colour and its light.
            val grey=if(on)null else ColorFilter.colorMatrix(ColorMatrix().apply{setToSaturation(0f)})
            val beat=.5f+.5f*kotlin.math.sin(phase.value*6.2832f)
            if(on)objectGlow(center,size.minDimension*.5f,.25f+.25f*beat)
            val orbit=(if(on)phase.value else .1f)*6.2832f
            objectArt(when(what){
                Preview.SOUND->R.drawable.obj_gramophone
                Preview.VOICE->R.drawable.obj_microphone
                Preview.SPELL->R.drawable.obj_d_wand
                Preview.MOTION->R.drawable.obj_star_gold
            },if(what==Preview.MOTION)center+androidx.compose.ui.geometry.Offset(kotlin.math.cos(orbit),kotlin.math.sin(orbit))*size.minDimension*.16f else center,
                size.minDimension*(if(what==Preview.MOTION).62f else .95f),alpha=if(on)1f else .6f,filter=grey)
        }
        Column(Modifier.weight(1f)){content()}
    }}
}

/** The loosest line each level is made for: a wavy one, a nearly right one, a right one. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.sensitivityPreview(level:Sensitivity){
    val p=Pen(this,center,size.minDimension/100f)
    val wobble=when(level){Sensitivity.STANDARD->7f;Sensitivity.STRICT->3.5f;Sensitivity.VERY_STRICT->0f}
    p.ring(Color(0xFF3A4A68),0f,0f,30f,2f)
    fun at(i:Int):Pair<Float,Float>{val a=i*6.2832f/36;val r=30f+wobble*kotlin.math.sin(a*4);return r*kotlin.math.cos(a) to r*kotlin.math.sin(a)}
    for(i in 0 until 36){val (x,y)=at(i);val (u,v)=at(i+1);p.line(Color(0xFFFFD27E),x,y,u,v,5f)}
}
