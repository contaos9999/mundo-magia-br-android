package br.com.mundomagia.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.net.InetAddress
import java.net.Socket
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** The network a match is bound to. The application only uses [LanWifiScope]; tests play on the internal network of one device. */
internal interface LanScope{
    val local:String
    val port:Int get()=LanDuelInvite.PORT
    fun active():Boolean
    fun peer(address:InetAddress):Boolean
    fun bind(socket:Socket)
}
internal class LanWifiScope(private val manager:ConnectivityManager,val network:Network,override val local:String,val prefix:Int):LanScope{
    override fun active():Boolean=runCatching{
        val caps=manager.getNetworkCapabilities(network)?:return false
        manager.activeNetwork==network&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)&&
            manager.getLinkProperties(network)?.linkAddresses?.any{it.address.hostAddress==local&&it.prefixLength==prefix}==true
    }.getOrDefault(false)
    override fun peer(address:InetAddress):Boolean=active()&&TvWire.privateIp(address.hostAddress.orEmpty())!=null&&
        WakePacket.broadcast(InetAddress.getByName(local).address,address.address,prefix)!=null
    override fun bind(socket:Socket){check(active());network.bindSocket(socket)}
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

private enum class LanPage{WHO,WAY,PIN,CODE}

/** What the child reads for each message of the link. Null: the screen already shows it. */
internal fun lanStatus(message:String):String?=when{
    message.startsWith("Aguardando")||message.startsWith("Convidado")||message.startsWith("Anfitrião")->null
    message.startsWith("Duelo concluído")->if("não salvo" in message)"O duelo terminou, mas o resultado não foi guardado." else if("sem ranking" in message)"O duelo terminou!" else "O duelo terminou! Resultado salvo nos dois celulares."
    "rede" in message&&"tempo" !in message->"O Wi-Fi caiu e o duelo acabou."
    "prazo" in message||"tempo" in message->"O tempo acabou. Vamos tentar de novo?"
    message.startsWith("Partida encerrada")->"O duelo parou. Vamos tentar de novo?"
    else->message
}

/** A duel that ended closes its own link, which then looks like a lost network. Only a link still in use may be lost:
 * without asking again after the wait, the winner's screen could be erased just as the duel ended. */
internal suspend fun watchLan(inUse:()->Boolean,available:()->Boolean,lost:()->Unit){
    while(inUse()){delay(500);if(inUse()&&!available()){lost();return}}
}

@Composable internal fun LanDuelPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority,
    onSelectedProfile:(String?)->Unit,ble:BleLab,speech:LocalSpeechLab,motionAllowed:Boolean=false,network:(Context)->LanScope?=LanWifiScope::current,requestBluetooth:()->Unit){
    val context=LocalContext.current
    val activity=context as? androidx.activity.ComponentActivity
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
    val statusNotice=remember{NoticeState("") };var status by statusNotice
    val epoch by rememberUpdatedState(stopEpoch)
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var selected by remember{mutableStateOf<String?>(null)}
    var scores by remember{mutableStateOf<List<LanPeerScore>>(emptyList())}
    var rankingError by remember{mutableStateOf(false)}
    var archivedSnapshots by remember{mutableStateOf<List<String>>(emptyList())}
    var archiveError by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    var cues by remember{mutableStateOf<List<DuelCue>>(emptyList())}
    // One question per page: who plays, create or enter, the adult's PIN, and for the guest the friend's code.
    var page by remember{mutableStateOf(LanPage.WHO)}
    val buttons=remember{mutableStateOf(false)}
    var hosting by remember{mutableStateOf(true)}
    var writing by remember{mutableStateOf(false)}
    var withWand by remember{mutableStateOf(false)}
    var results by remember{mutableStateOf(false)}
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
    fun clear(){authority.revoke(grant);grant=null;link?.stop();link=null;invitation="";entered="";pin="";state=null;role=-1;session=null;sentTurn=-1;mediaCue=null;mediaSecurity=null;cues=emptyList();withWand=false;writing=false;page=if(selected==null)LanPage.WHO else LanPage.WAY}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)clear()}
    DisposableEffect(Unit){onDispose{authority.revoke(grant);link?.stop()}}
    LaunchedEffect(link){
        val current=link?:return@LaunchedEffect
        watchLan({link===current},current::networkAvailable){clear();status="O Wi-Fi mudou e o duelo acabou."}
    }
    fun begin(host:Boolean){
        val profile=selected?.takeIf{id->profiles.any{it.id==id}}?:run{status="Escolha quem vai jogar.";return}
        val wifi=network(context)?:run{pin="";page=LanPage.WAY;status="Ligue o Wi-Fi da casa nos dois celulares.";return}
        val invite=if(host)null else LanDuelInvite.parse(entered,fixture=wifi.port==0)
        if(!host&&(invite==null||!wifi.peer(InetAddress.getByName(invite.host)))){invite?.secret?.fill(0);entered="";status="Esse código não serve. Peça um novo ao amigo.";return}
        val pass=pin.toCharArray();entered="";pin="";state=null;invitation="";mediaCue=null;mediaSecurity=null;cues=emptyList();busy=true;onStopAll();onSelectedProfile(profile);val expected=authority.generation();session=expected
        scope.launch{
            try{
                val authorized=withContext(Dispatchers.IO){vault.verify(pass)}
                if(authorized&&epoch!=expected)withTimeoutOrNull(1000){snapshotFlow{epoch}.first{it==expected}}
                if(!authorized||session!=expected||epoch!=expected||!wifi.active()){page=LanPage.PIN;status="Não deu certo. Confira o PIN e o Wi-Fi.";return@launch}
                val rank=withContext(Dispatchers.IO){
                    check(LocalDatabase.get(context).dao().profiles().any{it.id==profile})
                    LanRankingVault(context,profile).also{it.publicKey()}
                }
                if(session!=expected||epoch!=expected||selected!=profile||!wifi.active()){status="O duelo foi parado.";return@launch}
                val bound=protectedActionTarget("lan-duel",profile,host.toString(),wifi.local,invite?.host.orEmpty(),invite?.port?.toString().orEmpty())
                val issued=authority.issue(expected,ProtectedScope.LAN_DUEL,bound,authorized,true)
                if(issued==null){status="Não deu para começar. Tente de novo.";return@launch}
                val security=authority.securityContext()
                if(security.profileId!=profile){authority.revoke(issued);status="Não deu para começar. Tente de novo.";return@launch}
                grant=issued
                role=if(host)0 else 1;sentTurn=-1
                mediaSecurity=security
                val presentation=OpenCasterDuelMediaCursor()
                var created:LanDuelLink?=null
                val gate=LanDuelSecurity(authority,issued,profile,bound,security,wifi::active)
                val next=LanDuelLink(role,gate,{s->main.post{if(link===created&&gate.allowed()){state=s;invitation="";if(s.turn==0)refresh++}}},{message->main.post{
                    if(link===created){lanStatus(message)?.let{status=it};if(message.startsWith("Partida encerrada")||message.startsWith("Duelo concluído")){
                        if(message.startsWith("Partida encerrada")){presentation.cancel();mediaCue=null;mediaSecurity=null}
                        authority.revoke(issued);grant=null;link=null;invitation="";writing=false;withWand=false;if(state==null)page=LanPage.PIN;refresh++
                    }}
                }},rank=rank,onPresentation={s,move->main.post{
                    if(link===created&&gate.allowed()){
                        cues=if(move==null)emptyList() else listOf(DuelCue(s.turn,(s.turn-1)%2==0,move))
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
                if(host)next.host(wifi.local,wifi.port,peerAllowed=wifi::peer,onInvite={code->main.post{if(link===created)invitation=code}})
                else next.guest(checkNotNull(invite),wifi::bind)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){clear();status="Não deu para começar. Tente de novo."}
            finally{pass.fill('\u0000');if(link==null){authority.revoke(grant);grant=null;invite?.secret?.fill(0)};busy=false}
        }
    }
    val me=profiles.firstOrNull{it.id==selected}
    val lively=motionAllowed
    val wide=Modifier.fillMaxWidth().heightIn(min=56.dp)
    if(link==null&&state==null){
        StepTrack(page.ordinal+1,4)
        AccessibleSectionTitle(when(page){LanPage.WHO->"Quem vai jogar?";LanPage.WAY->"Criar ou entrar?";LanPage.PIN->"Chame um adulto";LanPage.CODE->"O código do amigo"},large=false)
        when(page){
            LanPage.WHO->{
                MagicGuidance("Dois celulares, no mesmo Wi-Fi.",details="Use a mesma rede Wi-Fi da casa. Cada celular usa o próprio perfil e o PIN do responsável. Os dois aparelhos assinam o resultado.")
                if(profiles.isEmpty())MagicGuidance("Crie seu perfil em Perfil.")
                PictureGrid(profiles){p->PictureCard(p.nickname,{selected=p.id;page=LanPage.WAY}){ProfileCrest(p.house,Modifier.size(84.dp))}}
            }
            LanPage.WAY->{
                MagicGuidance("Um cria. O outro entra.")
                PictureGrid(listOf(true,false)){create->PictureCard(if(create)"Criar" else "Entrar",{hosting=create;page=LanPage.PIN},
                    note=if(create)"Mostro o código" else "Leio o código"){PhonePicture(create,Modifier.size(110.dp))}}
            }
            LanPage.PIN->{
                MagicGuidance("O adulto digita o PIN deste celular.")
                OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(),
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth(),shape=MMBRControlShape)
                Button(enabled=!busy&&pin.length==6,onClick={if(hosting)begin(true) else page=LanPage.CODE},modifier=wide,shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text(if(hosting)"Criar duelo" else "Continuar")}
            }
            LanPage.CODE->if(busy)MagicGuidance("Entrando no duelo...") else {
                if(!writing&&activity!=null)InviteScanner(activity,authority,motionAllowed,{LanDuelInvite.parse(it)!=null}){code->entered=code;begin(false)}
                TextButton(onClick={writing=!writing;entered=""},modifier=Modifier.heightIn(min=48.dp)){Text(if(writing)"Usar a câmera" else "Usar o convite escrito")}
                if(writing){
                    OutlinedTextField(entered,{entered=it.take(4096)},label={Text("Convite escrito")},visualTransformation=PasswordVisualTransformation(),maxLines=3,modifier=Modifier.fillMaxWidth(),shape=MMBRControlShape)
                    Button(enabled=entered.isNotBlank(),onClick={begin(false)},modifier=wide,shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text("Entrar no duelo")}
                }
            }
        }
        if(page!=LanPage.WHO)OutlinedButton(enabled=!busy,onClick={
            entered="";writing=false
            if(page==LanPage.CODE)page=LanPage.PIN else{pin="";page=if(page==LanPage.PIN)LanPage.WAY else LanPage.WHO}
        },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=MMBRSecondaryColors()){Text("Voltar um passo")}
    }
    if(invitation.isNotEmpty()){
        StepTrack(4,4)
        AccessibleSectionTitle("Mostre este código",large=false)
        MagicGuidance("O amigo lê com a câmera dele.",details="O código vale por dois minutos e só uma vez. No outro celular, abra Duelo em rede e toque em Entrar.")
        InviteCode(invitation)
        TextButton(onClick={writing=!writing},modifier=Modifier.heightIn(min=48.dp)){Text(if(writing)"Esconder o convite escrito" else "Ver o convite escrito")}
        if(writing)SelectionContainer{Text(invitation,style=MaterialTheme.typography.bodySmall)}
    }else if(link!=null&&state==null)MagicGuidance(if(role==0)"Preparando o código..." else "Entrando no duelo...")
    state?.let{s->
        val mine=me?.nickname?:"Você"
        val names=if(role==0)mine to "Seu amigo" else "Seu amigo" to mine
        DuelArenaScene(s,names.first,names.second,cues,magicDuelOutcome(s.outcome,names.first,names.second),
            if(link==null)"O duelo parou." else if(s.turn%2==role)"Agora é a sua vez!" else "Agora é a vez do seu amigo.",lively)
        if(link!=null&&s.outcome==null&&s.turn%2==role&&sentTurn!=s.turn)DuelMovePad(s.turn,me?.id.orEmpty(),lively,buttons){move->
            if(session==epoch&&link?.submit(move)==true)sentTurn=s.turn
        }
    }
    val participant=link
    val participantGrant=grant
    val profile=selected
    if(state!=null&&link!=null&&state?.outcome==null)TextButton(onClick={withWand=!withWand},modifier=Modifier.heightIn(min=48.dp)){Text(if(withWand)"Guardar a varinha" else "Jogar com a varinha")}
    if(withWand&&participant!=null&&participantGrant!=null&&profile!=null&&session==epoch&&state?.outcome==null){
        val caster=ble.caster
        DisposableEffect(participant){onDispose{ble.disconnect()}}
        AccessibleSectionTitle("Sua varinha",large=false)
        MagicGuidance("Na sua vez, faça um feitiço: Stupefy ataca, Protego defende e Episkey cura.",details="Conecte a varinha vinculada a este perfil. No seu turno, use Stupefy para atacar, Protego para defender ou Episkey para recuperar energia.")
        Button(enabled=!ble.scanning&&caster.kind==null,onClick={if(ble.hasPermissions())ble.scan() else requestBluetooth()}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Buscar varinha Bluetooth")}
        MagicGuidance(ble.state)
        NearbyDevicesList(ble.devices,caster.kind==null&&!ble.connecting,ble::connect)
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
    if(link!=null||state!=null){
        val over=link==null
        val leave={clear();if(!over)status="Duelo encerrado."}
        if(over)Button(onClick=leave,modifier=wide,shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text("Jogar de novo")}
        else OutlinedButton(onClick=leave,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=MMBRSecondaryColors()){Text("Encerrar duelo")}
    }
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
    if(selected!=null&&link==null&&!busy)TextButton(onClick={results=!results},modifier=Modifier.heightIn(min=48.dp)){Text(if(results)"Fechar meus resultados" else "Ver meus resultados")}
    if(results&&selected!=null&&link==null){
        AccessibleSectionTitle("Meus duelos",large=false)
        if(rankingError)MagicGuidance("Não consegui abrir os resultados antigos.",details="Histórico protegido indisponível; nenhuma pontuação presumida.")
        else if(scores.isEmpty())MagicGuidance("Você ainda não terminou nenhum duelo aqui.")
        scores.forEach{score->MMBRSectionCard("Amigo "+score.peer.take(4)){Text("${score.matches} "+(if(score.matches==1)"duelo" else "duelos")+" · Você: ${score.points} pontos · Amigo: ${score.peerPoints} pontos")}}
        MagicGuidance("Seus resultados ficam guardados neste celular.",details="Chaves e recibos assinados ficam neste aparelho. Os resumos importados não adicionam pontos ao ranking atual.")
        if(archiveError)MagicGuidance("Não consegui abrir o resumo antigo. Ele continua guardado.",details="Resumo histórico indisponível; dados preservados.")
        if(archivedSnapshots.isNotEmpty())MMBRSectionCard("Resultados trazidos de outro celular"){
            archivedSnapshots.forEach{snapshot->
                val parts=snapshot.split(':')
                Text("${parts[0]} partidas registradas · ${parts[1]} pontos próprios · ${parts[2]} pontos adversários")
            }
            MagicGuidance("Estes são resultados de antes.",details="Cada resumo é uma fotografia histórica; não some resumos nem use como resultado confirmado.")
        }
    }
}
