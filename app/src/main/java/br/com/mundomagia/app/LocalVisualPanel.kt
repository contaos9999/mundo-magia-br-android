package br.com.mundomagia.app
import android.Manifest
import android.content.pm.PackageManager
import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlin.math.*

@Composable
fun LocalVisualPanel(onStart: () -> Unit, authority:ProtectedSessionAuthority, arEnabled: Boolean = false) {
    val context = LocalContext.current
    var effect by remember { mutableStateOf<LocalVisualEffect?>(null) }
    var recorded by rememberSaveable { mutableIntStateOf(0) }
    var spatialComplete by rememberSaveable { mutableStateOf(false) }
    var returnedTo2d by rememberSaveable { mutableStateOf(false) }
    val permissionNotice=remember{NoticeState("")};var permissionMessage by permissionNotice
    var requesting by remember { mutableStateOf(false) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ granted->
        requesting=false
        if(granted){permissionMessage="Permissão concedida. Toque novamente para iniciar a missão espacial."}
        else{permissionMessage="Câmera recusada; modo 2D permanece disponível.";returnedTo2d=true}
    }
    val fullSet = (1 shl LocalVisualEffect.entries.size) - 1
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK){spatialComplete=true;permissionMessage="Nova conquista: missão espacial concluída."}
        else {returnedTo2d=true;permissionMessage=it.data?.getStringExtra("mmbr.ar.fallback")?.take(500)?:"Missão espacial encerrada. O modo 2D continua disponível."}
    }
    val colors = MaterialTheme.colorScheme
    AccessibleSectionTitle("Missão dos três marcos", large = true)
    MagicGuidance("Encontre três símbolos mágicos.",details="Reúna três símbolos no modo 2D ou fixe três objetos no modo espacial.")
    if (arEnabled) {
        OutlinedButton(enabled=!requesting,onClick = {
            onStart()
            if(authority.decisionForLocalContext(authority.securityContext())!=PolicyDecision.LOCAL_ONLY){
                returnedTo2d=true;permissionMessage="Contexto AR indisponível."
            }else if(context.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
                requesting=true
                try{permission.launch(Manifest.permission.CAMERA)}catch(_:Exception){
                    requesting=false;returnedTo2d=true;permissionMessage="Permissão de câmera indisponível."
                }
            }else{
                permissionMessage=""
                launcher.launch(Intent(context, SpatialArActivity::class.java))
            }
        }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Iniciar missão espacial") }
    }
    NoticeText(permissionMessage,revision=permissionNotice.revision,persistent=requesting)
    if (returnedTo2d || !arEnabled) MagicGuidance("Modo 2D disponível sem câmera.")
    MMBROptionGrid(LocalVisualEffect.entries.toList()) { visual ->
        OutlinedButton(onClick = {
            onStart()
            effect = visual
            val before=recorded
            recorded = recorded or (1 shl visual.ordinal)
            if(before!=fullSet&&recorded==fullSet)permissionMessage="Nova conquista: missão 2D concluída."
        }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) {
            Text(when (visual) {
                LocalVisualEffect.LIGHT -> "Luz imaginária"
                LocalVisualEffect.SHIELD -> "Escudo imaginário"
                LocalVisualEffect.FLOWERS -> "Flores imaginárias"
            })
        }
    }
    if (spatialComplete) MMBRSectionCard("Missão espacial concluída.") { MagicAchievementSeal(true) }
    if (recorded == fullSet) MMBRSectionCard("Missão 2D concluída.") { MagicAchievementSeal(true) }
    val description=when(effect){LocalVisualEffect.LIGHT->"Círculos de luz";LocalVisualEffect.SHIELD->"Escudo circular";LocalVisualEffect.FLOWERS->"Flores geométricas";null->"Nenhum efeito"}
    Canvas(Modifier.fillMaxWidth().height(180.dp).background(colors.surfaceVariant).semantics{contentDescription=description}){
        val r=size.minDimension*0.3f
        when(effect){
            LocalVisualEffect.LIGHT->{for(i in 1..5)drawCircle(colors.primary.copy(alpha=0.15f+i*0.14f),r*(6-i)/5,center)}
            LocalVisualEffect.SHIELD->{drawCircle(colors.tertiary.copy(alpha=0.25f),r,center);drawCircle(colors.tertiary,r,center,style=Stroke(5.dp.toPx()));drawCircle(colors.primary,r*0.65f,center,style=Stroke(2.dp.toPx()))}
            LocalVisualEffect.FLOWERS->{for(i in 0..7){val a=i*PI/4;drawCircle(colors.secondary,r*0.36f,Offset(center.x+(cos(a)*r*0.65).toFloat(),center.y+(sin(a)*r*0.65).toFloat()))};drawCircle(colors.primary,r*0.28f,center)}
            null->Unit
        }
    }
    Text(description)
    OutlinedButton(onClick = { effect = null; recorded = 0; spatialComplete = false }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) {
        Text("Reiniciar missão")
    }
}
