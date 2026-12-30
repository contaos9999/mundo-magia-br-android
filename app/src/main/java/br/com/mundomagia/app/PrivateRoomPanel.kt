package br.com.mundomagia.app
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean
import br.com.mundomagia.domain.*

/** Only the address of the family's own server. Keys and invitations are never stored. */
internal class RoomServerStore(context:Context,name:String="private_room_server"){
    private val values=context.getSharedPreferences(name,Context.MODE_PRIVATE)
    fun read():String?=values.getString("origin",null)?.takeIf{PrivateRoomClient.endpoint(it)!=null}
    fun save(origin:String):Boolean=PrivateRoomClient.endpoint(origin)!=null&&values.edit().putString("origin",PrivateRoomClient.endpoint(origin).toString()).commit()
    fun clear():Boolean=values.edit().remove("origin").commit()
}

/** Área do responsável: without an address here, "Sala privada" does not appear in Multiplayer. */
@Composable internal fun RoomServerPanel(vault:ParentPinVault,store:RoomServerStore,onChange:()->Unit){
    val scope=rememberCoroutineScope()
    var saved by remember{mutableStateOf(store.read())}
    var origin by remember{mutableStateOf(saved.orEmpty())}
    var pin by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    val notice=remember{NoticeState("")};var message by notice
    AccessibleSectionTitle("Servidor da sala privada",large=false)
    MagicGuidance("Para amigos de longe.",details="A sala privada precisa de um servidor próprio na internet, com endereço HTTPS. Sem servidor, o jogo no mesmo celular e no mesmo Wi-Fi continua funcionando. As chaves são pedidas a cada partida e não ficam guardadas.")
    Text(saved?.let{"Servidor atual: $it"}?:"Nenhum servidor configurado.")
    OutlinedTextField(origin,{origin=it.take(200)},label={Text("Endereço do servidor (https)")},enabled=!busy,singleLine=true,modifier=Modifier.fillMaxWidth(),shape=MMBRControlShape)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(),
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth(),shape=MMBRControlShape)
    fun change(done:String,action:()->Boolean){
        val pass=pin.toCharArray();pin="";busy=true
        scope.launch{
            try{
                val ok=withContext(Dispatchers.IO){vault.verify(pass)&&action()}
                saved=store.read();if(ok)origin=saved.orEmpty();message=if(ok)done else "Não foi salvo. Confira o PIN."
                if(ok)onChange()
            }catch(e:CancellationException){throw e}catch(_:Exception){message="Não foi salvo. Tente de novo."}
            finally{pass.fill('\u0000');busy=false}
        }
    }
    val wide=Modifier.fillMaxWidth().heightIn(min=48.dp)
    Button(enabled=!busy&&pin.length==6&&origin.isNotBlank(),modifier=wide,onClick={
        val typed=origin.trim()
        if(PrivateRoomClient.endpoint(typed)==null)message="Endereço inválido. Ele começa com https." else change("Servidor salvo."){store.save(typed)}
    },shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text("Salvar servidor")}
    if(saved!=null)OutlinedButton(enabled=!busy&&pin.length==6,modifier=wide,onClick={change("Servidor removido."){store.clear()}},shape=MMBRControlShape,colors=MMBRSecondaryColors()){Text("Remover servidor")}
    NoticeText(message,revision=notice.revision)
}

@Composable internal fun PrivateRoomPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority,origin:String,motionAllowed:Boolean=false,transport:(RequestGate)->PrivateRoomTransport=PrivateRoomClient::transport){
    val scope=rememberCoroutineScope()
    val active=remember{AtomicBoolean(false)}
    var generation by remember{mutableStateOf<Int?>(null)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var requestGate by remember{mutableStateOf<RequestGate?>(null)}
    var joining by remember{mutableStateOf<Boolean?>(null)};var details by remember{mutableStateOf(false)}
    var cues by remember{mutableStateOf<List<DuelCue>>(emptyList())}
    val buttons=remember{mutableStateOf(false)}
    var roomId by remember{mutableStateOf("")}
    var key by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var leagueKey by remember { mutableStateOf("") }
    var standing by remember { mutableStateOf<RoomStanding?>(null) }
    var consent by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
    var room by remember{mutableStateOf<PrivateRoom?>(null)}
    var state by remember{mutableStateOf<PrivateRoomState?>(null)}
    val statusNotice=remember{NoticeState("") };var status by statusNotice
    fun clear(){authority.revoke(grant);grant=null;requestGate=null;active.set(false);room=null;state=null;cues=emptyList();key="";pin="";leagueKey="";standing=null;consent=false;generation=null}
    LaunchedEffect(stopEpoch){if(generation!=stopEpoch){clear()}}
    DisposableEffect(Unit){onDispose{clear()}}
    LaunchedEffect(requestGate){val current=requestGate?:return@LaunchedEffect;while(current.allowed())delay(100);if(requestGate===current){clear();status="O tempo da sala acabou."}}
    val wide=Modifier.fillMaxWidth().heightIn(min=56.dp)
    if(room==null&&joining==null){
        AccessibleSectionTitle("Criar ou entrar?",large=false)
        MagicGuidance("Para amigos de longe.",details="Usa o servidor próprio da família, com convite único e sessão de cinco minutos. Com chave da liga, a partida vale pontos no servidor.")
        PictureGrid(listOf(false,true)){join->PictureCard(if(join)"Entrar" else "Criar",{joining=join;roomId="";key="";status=""},
            note=if(join)"Tenho um convite" else "Faço o convite"){PictureTile(if(join)AdventurePicture.LETTER else AdventurePicture.DOOR,Modifier.size(92.dp))}}
    }else if(room==null){
        AccessibleSectionTitle("Chame um adulto",large=false)
        MagicGuidance("O adulto preenche esta parte.",details="O endereço usado é $origin. Ele é definido na Área do responsável. As chaves não ficam guardadas.")
        MMBRSectionCard {
        if(joining==true)OutlinedTextField(roomId,{roomId=it.take(64)},label={Text("Número da sala")},enabled=!busy,modifier=Modifier.fillMaxWidth(), shape = MMBRControlShape)
        OutlinedTextField(key,{key=it.take(64)},label={Text(if(joining==true)"Convite" else "Chave do responsável")},visualTransformation=PasswordVisualTransformation(),enabled=!busy,modifier=Modifier.fillMaxWidth(), shape = MMBRControlShape)
        OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),enabled=!busy,modifier=Modifier.fillMaxWidth(), shape = MMBRControlShape)
        AccessibleCheckbox("Autorizo somente este duelo privado",consent,!busy,{consent=it})
        TextButton(onClick={details=!details},modifier=Modifier.heightIn(min=48.dp)){Text(if(details)"Esconder a liga" else "Jogar valendo pontos da liga")}
        if(details)OutlinedTextField(leagueKey, { leagueKey = it.take(64) }, label = { Text("Chave da liga") },
            visualTransformation = PasswordVisualTransformation(), enabled = !busy,modifier=Modifier.fillMaxWidth(), shape = MMBRControlShape)
        }
        Button(modifier=wide,enabled=!busy&&consent&&pin.length==6&&(joining==false||roomId.isNotBlank())&&PrivateRoomClient.validSecret(key)&&
            (leagueKey.isEmpty()||PrivateRoomClient.validSecret(leagueKey)),onClick={
            val base=PrivateRoomClient.endpoint(origin)
            if(base==null){status="O endereço do servidor não serve.";return@Button}
            val pass=pin.toCharArray();val auth=key;val target=roomId.takeIf{joining==true}?.ifBlank{null}
            val ranked = leagueKey.ifEmpty { null }
            onStopAll();val expected=authority.generation();generation=expected;active.set(true);pin="";key="";leagueKey="";standing=null;busy=true
            scope.launch{try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                val access=ProtectedScope.REMOTE_ROOM
                val bound=protectedActionTarget(base.toString(),target.orEmpty(),if(ranked==null)"unranked" else "ranked")
                val issued=checkNotNull(authority.issue(expected,access,bound,verified&&active.get(),true))
                grant=issued
                check(authority.beginOnce(issued,access,bound))
                val gate=RemoteRoomGate(authority,issued,access,base,target,ranked,authority.securityContext())
                requestGate=gate
                val connected=withContext(Dispatchers.IO){
                    transport(gate).connect(base,auth,target,ranked){active.get()}
                }
                if(active.get()&&gate.allowed()){room=connected;status="Sala pronta!"}
                else clear()
            }catch(e:CancellationException){throw e}catch(_:Exception){clear();status="A sala não abriu. Confira o convite e o PIN."}finally{pass.fill('\u0000');busy=false}}
        }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text(if(joining==true)"Entrar na sala" else "Criar sala")}
        if(details)OutlinedButton(modifier=wide,enabled = !busy && consent && pin.length == 6 && PrivateRoomClient.validSecret(leagueKey), onClick = {
            val base = PrivateRoomClient.endpoint(origin)
            if (base == null) { status = "O endereço do servidor não serve."; return@OutlinedButton }
            val pass = pin.toCharArray()
            val credential = leagueKey
            onStopAll()
            val expected=authority.generation()
            generation = expected
            active.set(true)
            pin = ""
            key = ""
            leagueKey = ""
            standing = null
            busy = true
            scope.launch {
                try {
                    val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                    val access=ProtectedScope.REMOTE_RANKING
                    val bound=protectedActionTarget(base.toString(),"ranking")
                    val issued=checkNotNull(authority.issue(expected,access,bound,verified&&active.get(),true))
                    grant=issued
                    check(authority.beginOnce(issued,access,bound))
                    val gate=RemoteRoomGate(authority,issued,access,base,null,credential,authority.securityContext())
                    requestGate=gate
                    val result=withContext(Dispatchers.IO){
                        transport(gate).standing(base,credential){active.get()}
                    }
                    if(active.get()&&gate.allowed()){standing=result;status="Classificação confirmada."}
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (active.get()) status = "Classificação indisponível ou não autorizada."
                } finally {
                    authority.revoke(grant);grant=null;requestGate=null;active.set(false)
                    pass.fill('\u0000')
                    busy = false
                }
            }
        }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Ver meus pontos na liga") }
        OutlinedButton(enabled=!busy,onClick={clear();joining=null;details=false},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=MMBRSecondaryColors()){Text("Voltar um passo")}
    }else{
        val current=checkNotNull(room)
        val gate=checkNotNull(requestGate)
        if(state?.joined!=true)current.invite?.let{invite->
            AccessibleSectionTitle("Mande para o amigo",large=false)
            MagicGuidance("Envie o número e o convite.",details="O convite serve uma vez só. A sala fecha sozinha depois de cinco minutos.")
            SelectionContainer{Column{Text("Número da sala: "+current.room);Text("Convite: "+invite)}}
        }
        fun execute(move:String?){
            if(busy||!active.get()||!gate.allowed())return
            val before=state;val turn=before?.turn;busy=true
            scope.launch{try{val result=withContext(Dispatchers.IO){transport(gate).state(current,turn,move){active.get()}}
                if(active.get()&&gate.allowed()){state=result;cues=if(move!=null&&before!=null&&result.turn==before.turn+1)listOf(DuelCue(result.turn,current.role==0,DuelMove.valueOf(move))) else emptyList();status=""}
            } catch (e: CancellationException) {
                throw e
            } catch (_: RoomUnavailable) {
                if (active.get()) {
                    state = null
                    status = "A internet falhou. Toque em Ver a jogada do amigo. Sua jogada pode já ter valido."
                }
            } catch (_: Exception) {
                clear()
                status = "A sala fechou."
            } finally {
                busy = false
            }
        }
        }
        LaunchedEffect(current){execute(null)}
        current.rankingKey?.let { credential ->
            OutlinedButton(enabled = !busy, onClick = {
                busy = true
                standing = null
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            transport(gate).standing(current.endpoint, credential) { active.get() }
                        }
                        if (active.get()&&gate.allowed()) { standing = result; status = "Classificação confirmada." }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        if (active.get()) status = "Classificação indisponível ou não autorizada."
                    } finally {
                        busy = false
                    }
                }
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Ver meus pontos na liga") }
        }
        state?.let{s->
            val names=if(current.role==0)"Você" to "Seu amigo" else "Seu amigo" to "Você"
            val yours=s.joined&&s.outcome==null&&s.turn%2==current.role
            DuelArenaScene(DuelState(DuelFighter("first",s.life[0],s.shield[0]),DuelFighter("second",s.life[1],s.shield[1]),s.turn),names.first,names.second,cues,
                magicRemoteOutcome(s.outcome,names.first,names.second),if(!s.joined)"Esperando o amigo entrar." else if(yours)"Agora é a sua vez!" else "Agora é a vez do seu amigo.",motionAllowed)
            if(yours&&!busy)DuelMovePad(s.turn,current.room,motionAllowed,buttons){execute(it.name)}
        }
        val waiting=state.let{it==null||it.outcome==null&&(!it.joined||it.turn%2!=current.role)}
        if(waiting)Button(enabled=!busy,onClick={execute(null)},modifier=wide,shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text(if(state?.joined==false)"Ver se o amigo entrou" else "Ver a jogada do amigo")}
        OutlinedButton(enabled=!busy,onClick={
            busy=true;scope.launch{try{val ok=withContext(Dispatchers.IO){transport(gate).leave(current){active.get()}};status=if(ok)"Sala encerrada." else "A sala vai fechar sozinha."}
            catch(e:CancellationException){throw e}catch(_:Exception){status="A sala vai fechar sozinha."}finally{clear();busy=false}}
        }, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Encerrar sala")}
    }
    standing?.let {
        Text("${it.played} partidas · ${it.points} pontos · " + (it.position?.let { n -> "${n}º lugar" } ?: "sem posição"))
    }
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}
