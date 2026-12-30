package br.com.mundomagia.app
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        AccessibleCheckbox("Reduzir movimento: ocultar câmera e AR, manter experiências estáticas",value.reducedMotion,enabled,{onChange(value.copy(reducedMotion=it))},Modifier.testTag("localPreferenceReducedMotion"))
    }
    MMBRSectionCard("Quanto o desenho precisa ser certinho?") {
    Column(Modifier.selectableGroup()){
        for(option in Sensitivity.entries)Row(verticalAlignment=Alignment.CenterVertically){
            Canvas(Modifier.size(64.dp).clearAndSetSemantics{}){sensitivityPreview(option)}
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
    MMBRSectionCard{Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(10.dp),Alignment.CenterVertically){
        Canvas(Modifier.size(64.dp).clearAndSetSemantics{}){
            val p=Pen(this,center,size.minDimension/100f);val color=if(on)Color(0xFFFFD27E) else Color(0xFF5A6786)
            when(what){
                Preview.SOUND->{p.shape(color,-40f,-14f,-22f,-14f,0f,-34f,0f,34f,-22f,14f,-40f,14f);if(on)for(i in 1..2)p.arc(color.copy(alpha=if(phase.value*3>i)1f else .35f),2f,0f,14f*i,-50f,100f,6f)}
                Preview.VOICE->{p.oval(color,0f,-6f,80f,56f);p.shape(color,-22f,14f,-4f,18f,-28f,38f);if(on)for(i in -1..1)p.dot(Color(0xFF14243B),i*18f,-6f-4f*kotlin.math.sin((phase.value+i*.2f)*6.28f),6f)}
                Preview.SPELL->{p.line(Color(0xFFA9713F),-34f,34f,8f,-8f,8f);p.star(color,18f,-18f,if(on)16f+6f*phase.value else 14f)}
                Preview.MOTION->{val a=(if(on)phase.value else .1f)*6.28f;p.ring(color.copy(alpha=.4f),0f,0f,30f,2f);p.star(color,30f*kotlin.math.cos(a),30f*kotlin.math.sin(a),12f)}
            }
            if(!on)p.line(Color(0xFFFF8A7A),-34f,34f,34f,-34f,5f)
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
