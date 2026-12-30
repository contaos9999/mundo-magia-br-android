package br.com.mundomagia.app
import androidx.activity.ComponentActivity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import br.com.mundomagia.domain.ProtectedSessionAuthority

@Composable internal fun LocalArenaEntry(pinVault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,activity:ComponentActivity,authority:ProtectedSessionAuthority,onSelectedProfile:(String?)->Unit,motionAllowed:Boolean=false){
    val context=LocalContext.current
    val db=remember(context){LocalDatabase.get(context)}
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var chosen by remember{mutableStateOf<String?>(null)}
    val statusNotice=remember{NoticeState("Carregando perfis.") };var status by statusNotice
    LaunchedEffect(db){
        try{profiles=db.dao().profiles();status=if(profiles.isEmpty())"Crie perfis em Perfis, livro e escola." else "Escolha o primeiro jogador."}
        catch(e:CancellationException){throw e}catch(_:Exception){status="Perfis indisponíveis."}
    }
    AccessibleSectionTitle("Arena local sem servidor",large=true)
    MagicGuidance("Jogue com um amigo neste celular ou desafie o guardião.",details="Dois jogadores no mesmo aparelho, ou treino contra o guardião virtual. Não comprova identidade física de cada pessoa.")
    NoticeText(status,revision=statusNotice.revision,persistent=status=="Carregando perfis."||status=="Crie perfis em Perfis, livro e escola."||status=="Escolha o primeiro jogador.")
    MMBROptionGrid((profiles).toList()) { profile ->
        FilterChip(selected=profile.id==chosen,onClick={onStopAll();onSelectedProfile(profile.id);if(authority.securityContext().profileId==profile.id){chosen=profile.id;status="Primeiro jogador selecionado."}else{chosen=null;status="Troca de perfil recusada; nenhuma partida iniciada."}},label={Text(profile.nickname)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    profiles.singleOrNull{it.id==chosen}?.let{profile->key(profile.id){VirtualDuelPanel(db,profile,profiles,true,onStopAll,stopEpoch,activity,pinVault,authority,motionAllowed)}}
}
