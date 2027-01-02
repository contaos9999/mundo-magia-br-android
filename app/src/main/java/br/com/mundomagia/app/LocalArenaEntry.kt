package br.com.mundomagia.app
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import br.com.mundomagia.domain.ProtectedSessionAuthority

@Composable internal fun LocalArenaEntry(stopEpoch:Int,onStopAll:()->Unit,activity:ComponentActivity,authority:ProtectedSessionAuthority,onSelectedProfile:(String?)->Unit,motionAllowed:Boolean=false,minConfidence:Double=.85){
    val context=LocalContext.current
    val db=remember(context){LocalDatabase.get(context)}
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var chosen by remember{mutableStateOf<String?>(null)}
    val statusNotice=remember{NoticeState("Carregando perfis.") };var status by statusNotice
    LaunchedEffect(db){
        try{profiles=db.dao().profiles();status=if(profiles.isEmpty())"Crie seu perfil em Perfil." else "Escolha o primeiro jogador."}
        catch(e:CancellationException){throw e}catch(_:Exception){status="Não consegui abrir os perfis."}
    }
    val first=profiles.singleOrNull{it.id==chosen}
    if(first!=null){
        key(first.id){VirtualDuelPanel(db,first,profiles,true,onStopAll,stopEpoch,activity,authority,motionAllowed,minConfidence,arena=true,
            onLeaveArena={onStopAll();chosen=null;status="Escolha o primeiro jogador."})}
        return
    }
    StepTrack(1,2)
    AccessibleSectionTitle("Quem começa?",large=false)
    MagicGuidance("Dois amigos, um celular só!",details="Dois jogadores no mesmo aparelho, ou treino contra o guardião virtual. Não comprova identidade física de cada pessoa.")
    NoticeText(status,revision=statusNotice.revision,persistent=status in setOf("Carregando perfis.","Crie seu perfil em Perfil.","Escolha o primeiro jogador."))
    PictureGrid(profiles) { profile ->
        PictureCard(profile.nickname,{
            onStopAll();onSelectedProfile(profile.id)
            if(authority.securityContext().profileId==profile.id)chosen=profile.id
            else{chosen=null;status="Não consegui trocar de perfil. Tente de novo."}
        }){ProfileCrest(profile.house,Modifier.size(84.dp))}
    }
}
