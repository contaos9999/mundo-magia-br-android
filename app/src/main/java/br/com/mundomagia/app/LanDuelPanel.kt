package br.com.mundomagia.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import java.net.InetAddress
import java.net.Socket
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal class LanWifiScope(private val manager:ConnectivityManager,val network:Network,val local:String,val prefix:Int){
    fun active():Boolean=runCatching{
        val caps=manager.getNetworkCapabilities(network)?:return false
        manager.activeNetwork==network&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)&&
            manager.getLinkProperties(network)?.linkAddresses?.any{it.address.hostAddress==local&&it.prefixLength==prefix}==true
    }.getOrDefault(false)
    fun peer(address:InetAddress):Boolean=active()&&TvWire.privateIp(address.hostAddress.orEmpty())!=null&&
        WakePacket.broadcast(InetAddress.getByName(local).address,address.address,prefix)!=null
    fun bind(socket:Socket){check(active());network.bindSocket(socket)}
    companion object{
        fun current(context:Context):LanWifiScope?=runCatching{
            val manager=context.getSystemService(ConnectivityManager::class.java)?:return null
            val network=manager.activeNetwork?:return null
            val links=manager.getLinkProperties(network)?:return null
            val local=links.linkAddresses.singleOrNull{TvWire.privateIp(it.address.hostAddress.orEmpty())!=null&&it.prefixLength in 16..30}?:return null
            LanWifiScope(manager,network,checkNotNull(local.address.hostAddress),local.prefixLength).takeIf{it.active()}
        }.getOrNull()
    }
}

@Composable internal fun LanDuelPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority,
    onSelectedProfile:(String?)->Unit,ble:BleLab,speech:LocalSpeechLab,motionAllowed:Boolean=false,requestBluetooth:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val main=remember{Handler(Looper.getMainLooper())}
    var link by remember{mutableStateOf<LanDuelLink?>(null)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var invitation by remember{mutableStateOf("")}
    var entered by remember{mutableStateOf("")}
    var pin by remember{mutableStateOf("")}
    var state by remember{mutableStateOf<DuelState?>(null)}
    var role by remember{mutableIntStateOf(-1)}
    var session by remember{mutableStateOf<Int?>(null)}
    var busy by remember{mutableStateOf(false)}
    var sentTurn by remember{mutableIntStateOf(-1)}
    var mediaCue by remember{mutableStateOf<OpenCasterEventMedia.Cue?>(null)}
    var mediaSecurity by remember{mutableStateOf<SecurityContext?>(null)}
    val statusNotice=remember{NoticeState("Nenhuma partida Wi-Fi iniciada.") };var status by statusNotice
    val epoch by rememberUpdatedState(stopEpoch)
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var selected by remember{mutableStateOf<String?>(null)}
    var scores by remember{mutableStateOf<List<LanPeerScore>>(emptyList())}
    var rankingError by remember{mutableStateOf(false)}
    var archivedSnapshots by remember{mutableStateOf<List<String>>(emptyList())}
    var archiveError by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    LaunchedEffect(Unit){
        try{profiles=LocalDatabase.get(context).dao().profiles()}
        catch(e:CancellationException){throw e}
        catch(_:Exception){rankingError=true}
    }
    LaunchedEffect(selected,refresh){
        scores=emptyList();rankingError=false;archivedSnapshots=emptyList();archiveError=false
        val id=selected?:return@LaunchedEffect
        try{archivedSnapshots=withContext(Dispatchers.IO){PortableExperienceStore(context).read("lan/$id")?.let(PortableExperienceCodec::lan).orEmpty()}}
        catch(e:CancellationException){throw e}catch(_:Exception){archiveError=true}
        try{scores=withContext(Dispatchers.IO){LanRankingVault(context,id).standings()}}
        catch(e:CancellationException){throw e}
        catch(_:Exception){rankingError=true}
    }
    fun clear(){authority.revoke(grant);grant=null;link?.stop();link=null;invitation="";entered="";pin="";state=null;role=-1;session=null;sentTurn=-1;mediaCue=null;mediaSecurity=null}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)clear()}
    DisposableEffect(Unit){onDispose{authority.revoke(grant);link?.stop()}}
    LaunchedEffect(link){
        val current=link?:return@LaunchedEffect
        while(link===current){delay(500);if(!current.networkAvailable()){clear();status="Rede Wi-Fi alterada; partida encerrada.";break}}
    }
    fun begin(host:Boolean){
        val profile=selected?.takeIf{id->profiles.any{it.id==id}}?:run{status="Selecione um perfil local.";return}
        val wifi=LanWifiScope.current(context)?:run{status="Rede Wi-Fi privada única indisponível; use a arena no mesmo aparelho.";return}
        val invite=if(host)null else LanDuelInvite.parse(entered)
        if(!host&&(invite==null||!wifi.peer(InetAddress.getByName(invite.host)))){invite?.secret?.fill(0);status="Convite inválido ou fora da mesma rede.";return}
        val pass=pin.toCharArray();entered="";pin="";state=null;invitation="";mediaCue=null;mediaSecurity=null;busy=true;onStopAll();onSelectedProfile(profile);val expected=authority.generation();session=expected
        scope.launch{
            try{
                val authorized=withContext(Dispatchers.IO){vault.verify(pass)}
                if(authorized&&epoch!=expected)withTimeoutOrNull(1000){snapshotFlow{epoch}.first{it==expected}}
                if(!authorized||session!=expected||epoch!=expected||!wifi.active()){status="Autorização ou rede indisponível.";return@launch}
                val rank=withContext(Dispatchers.IO){
                    check(LocalDatabase.get(context).dao().profiles().any{it.id==profile})
                    LanRankingVault(context,profile).also{it.publicKey()}
                }
                if(session!=expected||epoch!=expected||selected!=profile||!wifi.active()){status="Sessão revogada.";return@launch}
                val bound=protectedActionTarget("lan-duel",profile,host.toString(),wifi.local,invite?.host.orEmpty(),invite?.port?.toString().orEmpty())
                val issued=authority.issue(expected,ProtectedScope.LAN_DUEL,bound,authorized,true)
                if(issued==null){status="Autorização central indisponível.";return@launch}
                val security=authority.securityContext()
                if(security.profileId!=profile){authority.revoke(issued);status="Perfil de segurança divergente.";return@launch}
                grant=issued
                role=if(host)0 else 1;sentTurn=-1
                mediaSecurity=security
                val presentation=OpenCasterDuelMediaCursor()
                var created:LanDuelLink?=null
                val gate=LanDuelSecurity(authority,issued,profile,bound,security,wifi::active)
                val next=LanDuelLink(role,gate,{s->main.post{if(link===created&&gate.allowed()){state=s;invitation="";if(s.turn==0)refresh++}}},{message->main.post{
                    if(link===created){status=if(message.startsWith("Duelo concluído"))magicDuelOutcome(state?.outcome)?.let{"$it. $message"}?:message else message;if(message.startsWith("Partida encerrada")||message.startsWith("Duelo concluído")){
                        if(message.startsWith("Partida encerrada")){presentation.cancel();mediaCue=null;mediaSecurity=null}
                        authority.revoke(issued);grant=null;link=null;invitation="";refresh++
                    }}
                }},rank=rank,onPresentation={s,move->main.post{
                    if(link===created&&gate.allowed()){
                        val cue=if(s.turn==0) presentation.start()
                            else move?.let{presentation.round(s.turn,duelMediaEvent(it),s.outcome!=null)}
                        // The local physical cast already owns its confirmation and optional payoff.
                        val localPhysical=s.turn>0&&(s.turn-1)%2==role&&sentTurn!=s.turn-1
                        mediaCue=cue.takeUnless{localPhysical}
                    }
                }},onFinalPresentation={s->main.post{
                    if(link===created&&gate.allowed()){
                        val won=(role==0&&s.outcome==DuelOutcome.FIRST_WINS)||(role==1&&s.outcome==DuelOutcome.SECOND_WINS)
                        mediaCue=presentation.finish(won)
                    }
                }})
                created=next;link=next
                if(host)next.host(wifi.local,peerAllowed=wifi::peer,onInvite={code->main.post{if(link===created)invitation=code}})
                else next.guest(checkNotNull(invite),wifi::bind)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){status="Falha ao iniciar partida local.";clear()}
            finally{pass.fill('\u0000');if(link==null){authority.revoke(grant);grant=null;invite?.secret?.fill(0)};busy=false}
        }
    }
    AccessibleSectionTitle("Duelo privado entre dois celulares")
    MagicGuidance("Chame um amigo que esteja na mesma casa, com outro celular.",details="Use a mesma rede Wi-Fi privada e compartilhe o convite pessoalmente. Cada celular usa seu perfil e PIN. Os dois aparelhos assinam o resultado para o ranking privado.")
    if(link==null){
        if(profiles.isEmpty())MagicGuidance("Crie seu perfil mágico antes de entrar na arena.")
        MMBROptionGrid((profiles).toList()) { profile ->
            FilterChip(selected=selected==profile.id,enabled=!busy,onClick={selected=profile.id},label={Text(profile.nickname)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
        }
        MMBRSectionCard("Autorização da partida") {
        OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável local")},enabled=!busy,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
        }
        Button(enabled=!busy&&selected!=null&&pin.length==6,onClick={begin(true)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Criar partida Wi-Fi")}
        OutlinedTextField(entered,{entered=it.take(4096)},label={Text("Convite completo do anfitrião")},enabled=!busy,visualTransformation=PasswordVisualTransformation(),maxLines=3, shape = MMBRControlShape)
        OutlinedButton(enabled=!busy&&selected!=null&&pin.length==6&&entered.isNotBlank(),onClick={begin(false)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Entrar na partida Wi-Fi")}
    }
    val participant=link
    val participantGrant=grant
    val profile=selected
    if(participant!=null&&participantGrant!=null&&profile!=null&&session==epoch&&state?.outcome==null){
        val caster=ble.caster
        DisposableEffect(participant){onDispose{ble.disconnect()}}
        AccessibleSectionTitle("Varinha do jogador local")
        MagicGuidance("Na sua vez, faça um feitiço: Stupefy ataca, Protego defende e Episkey cura.",details="Conecte a varinha vinculada a este perfil. No seu turno, use Stupefy para atacar, Protego para defender ou Episkey para recuperar energia.")
        Button(enabled=!ble.scanning&&caster.kind==null,onClick={if(ble.hasPermissions())ble.scan() else requestBluetooth()}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Buscar varinha Bluetooth")}
        MagicGuidance(ble.state)
        MMBROptionGrid(ble.devices.toList()) { device -> OutlinedButton(enabled=caster.kind==null&&!ble.connecting,onClick={ble.connect(device)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(device.label)}}
        if(caster.kind!=null)OutlinedButton(onClick=ble::requestDisconnect, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Desconectar Bluetooth")}
        if(caster.kind==CasterKind.WAND){
            val address=caster.wandAddress()
            val binding by produceState<WandBinding?>(null,participant,caster.connectionToken,address,profile){
                value=null
                if(address!=null)value=withContext(Dispatchers.IO){
                    runCatching{WandBindingVault(context).read(address)}.getOrNull()?.takeIf{it.profileId==profile}
                }
            }
            if(binding==null)MagicGuidance("Primeiro, diga qual varinha é a sua, em Dispositivos.",details="Vincule esta varinha ao perfil na seção Varinha e caixa antes de jogar.")
            else {
                ParentPinPanel(caster,vault,participantGrant)
                Button(enabled=caster.authorized&&!caster.subscribed&&!caster.busy,onClick=caster::subscribe, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Habilitar movimentos")}
                val turn=state?.takeIf{it.turn%2==role&&sentTurn!=it.turn}?.turn
                val wand=checkNotNull(binding)
                key(participant,caster.connectionToken,wand.modelScope){
                    PhysicalLearningPanel(caster,stopEpoch,wand,speech,vault,turn){intent,capturedTurn->
                        authority.submitDuelGesture(participantGrant,intent){move,stillAllowed->
                            participant.submitPhysical(move,capturedTurn,stillAllowed)
                        }
                    }
                }
            }
        }
    }
    OpenCasterDuelFeedback(mediaCue,mediaSecurity,authority,motionAllowed,stillAllowed={
        session==epoch&&selected==mediaSecurity?.profileId&&!speech.speaking&&speech.optionalVisualCue==null&&
            (if(mediaCue?.event==OpenCasterEventMedia.Event.DUEL_VICTORY)state?.outcome!=null
                else link?.networkAvailable()==true&&grant!=null)
    }){cue->if(mediaCue==cue)mediaCue=null}
    if(invitation.isNotEmpty())SelectionContainer{Text(invitation)}
    state?.let{s->
        MagicArenaBoard("Jogador 1",s.first.life,s.first.shield,"Jogador 2",s.second.life,s.second.shield,
            s.turn,magicDuelOutcome(s.outcome),if(s.turn%2==role)"Seu turno" else "Turno do outro jogador")
        MMBROptionGrid(DuelMove.entries.toList()) { move -> OutlinedButton(enabled=link!=null&&s.outcome==null&&s.turn%2==role&&sentTurn!=s.turn,onClick={
            if(session==epoch&&link?.submit(move)==true)sentTurn=s.turn
        }, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(when(move){DuelMove.ATTACK->"Ataque virtual";DuelMove.DEFEND->"Defender";DuelMove.REST->"Recuperar energia"})}
        }
    }
    OutlinedButton(onClick={clear();status="Partida local encerrada."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Encerrar partida Wi-Fi")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||invitation.isNotEmpty())
    if(selected!=null){
        AccessibleSectionTitle("Ranking privado deste perfil")
        if(rankingError)MagicGuidance("Não consegui abrir os resultados antigos.",details="Histórico protegido indisponível; nenhuma pontuação presumida.")
        else if(scores.isEmpty())MagicGuidance("Você ainda não terminou nenhum duelo aqui.")
        MMBROptionGrid(scores.toList()) { score -> Text("Adversário "+score.peer.take(12)+" · "+score.matches+" partida(s) · Seus pontos: "+score.points+" · Adversário: "+score.peerPoints) }
        MagicGuidance("Seus resultados ficam guardados neste celular.",details="Chaves e recibos assinados ficam neste aparelho. Os resumos importados não adicionam pontos ao ranking atual.")
        if(archiveError)MagicGuidance("Não consegui abrir o resumo antigo. Ele continua guardado.",details="Resumo histórico indisponível; dados preservados.")
        if(archivedSnapshots.isNotEmpty())MMBRSectionCard("Histórico LAN importado — não competitivo"){
            archivedSnapshots.forEach{snapshot->
                val parts=snapshot.split(':')
                Text("${parts[0]} partidas registradas · ${parts[1]} pontos próprios · ${parts[2]} pontos adversários")
            }
            MagicGuidance("Estes são resultados de antes.",details="Cada resumo é uma fotografia histórica; não some resumos nem use como resultado confirmado.")
        }
    }
}
