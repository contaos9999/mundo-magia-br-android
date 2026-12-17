package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*

/** Association requires explicit parental PIN and the still-current identified GATT connection. */
@Composable internal fun WandBindingPanel(lab:CasterLab,pinVault:ParentPinVault,stopEpoch:Int):WandBinding?{
    val context=LocalContext.current
    val db=remember(context){LocalDatabase.get(context)}
    val store=remember(context){WandBindingVault(context)}
    val scope=rememberCoroutineScope()
    val connection=lab.connectionToken
    val address=lab.wandAddress()
    val epoch by rememberUpdatedState(stopEpoch)
    var profiles by remember(connection){mutableStateOf<List<ProfileRow>>(emptyList())}
    var selected by remember(connection){mutableStateOf<String?>(null)}
    var binding by remember(connection){mutableStateOf<WandBinding?>(null)}
    var pin by remember(connection){mutableStateOf("")}
    var ready by remember(connection){mutableStateOf(false)}
    var busy by remember(connection){mutableStateOf(false)}
    val statusNotice=remember(connection){NoticeState("Carregando vínculo local.") };var status by statusNotice
    LaunchedEffect(connection){
        try{
            profiles=db.dao().profiles()
            binding=address?.let{store.read(it)}?.takeIf{b->profiles.any{it.id==b.profileId}}
            selected=binding?.profileId
            ready=address!=null
            status=if(binding==null)"Varinha sem vínculo local reconhecido." else "Vínculo local registrado."
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Vínculo protegido indisponível."}
    }
    fun change(revoke:Boolean){
        val profile=selected?:return
        val raw=address?:return
        lab.cancelSceneHandoff()
        val pass=pin.toCharArray();pin="";busy=true;val started=epoch
        scope.launch{
            try{
                val verified=withContext(Dispatchers.IO){pinVault.verify(pass)}
                val active={lab.connectionToken==connection&&lab.wandAddress()==raw&&epoch==started&&!lab.capturing}
                if(!verified||!active()){status="Autorização recusada ou conexão alterada.";return@launch}
                if(revoke){
                    if(store.revoke(profile,true,active)){binding=null;status="Vínculo revogado. Modelo anterior não será reutilizado."}
                    else status="Vínculo não revogado."
                }else{
                    binding=store.bind(raw,profile,true,active)
                    status=if(binding!=null)"Vínculo local salvo. Autorize a sessão separadamente." else "Vínculo recusado: perfil ou varinha já associado."
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){status="Não foi possível alterar vínculo."}
            finally{pass.fill('\u0000');busy=false}
        }
    }
    MMBRSectionCard("Identificação do vínculo") {
    AccessibleSectionTitle("Vínculo da varinha ao jogador")
    Text("Identificador local protegido; não comprova identidade criptográfica da varinha. Endereço variável pode exigir novo vínculo. Não concede autorização de comando.")
    }
    MMBROptionGrid((profiles).toList()) { p ->
        FilterChip(selected==p.id,onClick={selected=p.id},enabled=ready&&!busy&&!lab.capturing,label={Text(p.nickname)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável para vínculo")},visualTransformation=PasswordVisualTransformation(),enabled=ready&&!busy&&!lab.capturing, shape = MMBRControlShape)
    Button(enabled=ready&&!busy&&!lab.capturing&&selected!=null&&pin.length==6&&binding==null,onClick={change(false)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Vincular varinha conectada")}
    OutlinedButton(enabled=ready&&!busy&&!lab.capturing&&selected!=null&&pin.length==6,onClick={change(true)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Revogar vínculo do perfil selecionado")}
    NoticeText(status,revision=statusNotice.revision,persistent=status !in setOf("Vínculo revogado. Modelo anterior não será reutilizado.","Vínculo local salvo. Autorize a sessão separadamente.","Vínculo recusado: perfil ou varinha já associado.","Autorização recusada ou conexão alterada."))
    return binding?.takeIf{b->profiles.any{it.id==b.profileId}&&!busy}
}
