package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

/** Association needs one tap, with a question before undoing it, and the still-current identified GATT connection. */
@Composable internal fun wandBindingPanel(lab:CasterLab,stopEpoch:Int):WandBinding?{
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
    var asking by remember(connection){mutableStateOf(false)}
    var ready by remember(connection){mutableStateOf(false)}
    var busy by remember(connection){mutableStateOf(false)}
    val statusNotice=remember(connection){NoticeState("Vendo de quem é a varinha...") };var status by statusNotice
    LaunchedEffect(connection){
        try{
            profiles=db.dao().profiles()
            binding=address?.let{store.read(it)}?.takeIf{b->profiles.any{it.id==b.profileId}}
            selected=binding?.profileId
            ready=address!=null
            status=if(binding==null)"Esta varinha ainda não tem dono." else "Esta varinha já tem dono."
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Vínculo protegido indisponível."}
    }
    fun change(revoke:Boolean){
        val profile=selected?:return
        val raw=address?:return
        lab.cancelSceneHandoff()
        busy=true;val started=epoch
        scope.launch{
            try{
                val active={lab.connectionToken==connection&&lab.wandAddress()==raw&&epoch==started&&!lab.capturing}
                if(!active()){status="A conexão mudou. Tente de novo.";return@launch}
                if(revoke){
                    if(store.revoke(profile,active)){binding=null;status="Esta varinha não é mais deste perfil."}
                    else status="Não deu para separar a varinha. Tente de novo."
                }else{
                    binding=store.bind(raw,profile,active)
                    status=if(binding!=null)"Pronto! Esta varinha é deste perfil." else "Este perfil já tem varinha, ou a varinha já tem dono."
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){status="Não deu para mudar a varinha. Tente de novo."}
            finally{busy=false}
        }
    }
    MMBRSectionCard("De quem é a varinha?") {
    AccessibleSectionTitle("A varinha de cada um")
    MagicGuidance("Diga qual varinha é a sua.",details="Identificador local protegido; não comprova identidade criptográfica da varinha. Endereço variável pode exigir novo vínculo. Não concede autorização de comando.")
    }
    MMBROptionGrid((profiles).toList()) { p ->
        FilterChip(selected==p.id,onClick={selected=p.id},enabled=ready&&!busy&&!lab.capturing,label={Text(p.nickname)}, shape = MMBRControlShape, colors = mmbrChoiceColors())
    }
    Button(enabled=ready&&!busy&&!lab.capturing&&selected!=null&&binding==null,onClick={change(false)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Esta varinha é minha")}
    OutlinedButton(enabled=ready&&!busy&&!lab.capturing&&binding!=null&&selected==binding?.profileId,onClick={asking=true}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Separar a varinha deste perfil")}
    if(asking)MagicConfirmDialog(onDismissRequest={asking=false},title={Text("Tem certeza?")},
        text={Text("A varinha deixa de ser de "+(profiles.firstOrNull{it.id==selected}?.nickname?:"este perfil")+". Os movimentos já ensinados continuam guardados.")},
        confirmButton={TextButton(onClick={asking=false;change(true)}){Text("Sim, separar")}},
        dismissButton={TextButton(onClick={asking=false}){Text("Não")}})
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status=="Esta varinha ainda não tem dono."||status=="Esta varinha já tem dono."||status=="Vendo de quem é a varinha...")
    return binding?.takeIf{b->profiles.any{it.id==b.profileId}&&!busy}
}
