package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean
import br.com.mundomagia.domain.*

@Composable fun PrivateRoomPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    val scope=rememberCoroutineScope()
    val active=remember{AtomicBoolean(false)}
    var generation by remember{mutableStateOf<Int?>(null)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var requestGate by remember{mutableStateOf<RequestGate?>(null)}
    var origin by remember{mutableStateOf("")};var roomId by remember{mutableStateOf("")}
    var key by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var leagueKey by remember { mutableStateOf("") }
    var standing by remember { mutableStateOf<RoomStanding?>(null) }
    var consent by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
    var room by remember{mutableStateOf<PrivateRoom?>(null)}
    var state by remember{mutableStateOf<PrivateRoomState?>(null)}
    val statusNotice=remember{NoticeState("Modo remoto opcional; nenhum servidor padrão.") };var status by statusNotice
    fun clear(){authority.revoke(grant);grant=null;requestGate=null;active.set(false);room=null;state=null;key="";pin="";leagueKey="";standing=null;consent=false;generation=null}
    LaunchedEffect(stopEpoch){if(generation!=stopEpoch){clear()}}
    DisposableEffect(Unit){onDispose{clear()}}
    LaunchedEffect(requestGate){val current=requestGate?:return@LaunchedEffect;while(current.allowed())delay(100);if(requestGate===current){clear();status="Autorização encerrada; eventual sala remota expira."}}
    AccessibleSectionTitle("Sala privada de duelo virtual")
    Text("Servidor HTTPS próprio, convite único, sessão de cinco minutos. Com chave da liga, ambos os jogadores disputam uma partida com pontuação persistente. A arena local funciona sem servidor.")
    if(room==null){
        MMBRSectionCard("Conexão e autorização") {
        OutlinedTextField(origin,{origin=it.take(200)},label={Text("Origem HTTPS autorizada")},enabled=!busy, shape = MMBRControlShape)
        OutlinedTextField(roomId,{roomId=it.take(64)},label={Text("ID da sala (vazio para criar)")},enabled=!busy, shape = MMBRControlShape)
        OutlinedTextField(key,{key=it.take(64)},label={Text("Chave do responsável ou convite")},visualTransformation=PasswordVisualTransformation(),enabled=!busy, shape = MMBRControlShape)
        OutlinedTextField(leagueKey, { leagueKey = it.take(64) }, label = { Text("Chave da liga, se autorizado") },
            visualTransformation = PasswordVisualTransformation(), enabled = !busy, shape = MMBRControlShape)
        OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável local")},visualTransformation=PasswordVisualTransformation(),enabled=!busy, shape = MMBRControlShape)
        FilterChip(selected=consent,onClick={consent=!consent},label={Text("Autorizar somente duelo privado")},enabled=!busy, shape = MMBRControlShape, colors = MMBRChoiceColors())
        }
        Button(enabled=!busy&&consent&&pin.length==6&&PrivateRoomClient.validSecret(key)&&
            (leagueKey.isEmpty()||PrivateRoomClient.validSecret(leagueKey)),onClick={
            val base=PrivateRoomClient.endpoint(origin)
            if(base==null){status="Endereço HTTPS inválido.";return@Button}
            val pass=pin.toCharArray();val auth=key;val target=roomId.ifBlank{null}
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
                    PrivateRoomClient.connect(base,auth,target,ranked,gate){active.get()}
                }
                if(active.get()&&gate.allowed()){room=connected;status="Sala autenticada. Atualize o estado para jogar."}
                else clear()
            }catch(e:CancellationException){throw e}catch(_:Exception){clear();status="Sala indisponível ou convite recusado. Use a arena local."}finally{pass.fill('\u0000');busy=false}}
        }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Autorizar e conectar")}
        OutlinedButton(enabled = !busy && consent && pin.length == 6 && PrivateRoomClient.validSecret(leagueKey), onClick = {
            val base = PrivateRoomClient.endpoint(origin)
            if (base == null) { status = "Endereço HTTPS inválido."; return@OutlinedButton }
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
                        PrivateRoomClient.standing(base,credential,gate){active.get()}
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
        }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Consultar minha classificação") }
    }else{
        val current=checkNotNull(room)
        val gate=checkNotNull(requestGate)
        Text("Sala: "+current.room)
        current.invite?.takeIf{state?.joined!=true}?.let{Text("Convite de uso único: "+it)}
        fun execute(move:String?){
            if(busy||!active.get()||!gate.allowed())return
            val turn=state?.turn;busy=true
            scope.launch{try{val result=withContext(Dispatchers.IO){PrivateRoomClient.state(current,turn,move,gate){active.get()}}
                if(active.get()&&gate.allowed()){state=result;status="Estado confirmado pelo servidor."}
            } catch (e: CancellationException) {
                throw e
            } catch (_: RoomUnavailable) {
                if (active.get()) {
                    state = null
                    status = "Conexão indisponível. Atualize o estado ao reconectar. A jogada anterior pode ter sido registrada."
                }
            } catch (_: Exception) {
                clear()
                status = "Sessão recusada ou dados da sala inválidos. A arena local está disponível."
            } finally {
                busy = false
            }
        }
        }
        Button(enabled=!busy,onClick={execute(null)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Atualizar estado")}
        current.rankingKey?.let { credential ->
            OutlinedButton(enabled = !busy, onClick = {
                busy = true
                standing = null
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            PrivateRoomClient.standing(current.endpoint, credential,gate) { active.get() }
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
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Consultar minha classificação") }
        }
        state?.let{s->
            MMBRSectionCard("Placar da sala") { Text("Vidas: "+s.life.joinToString(" / ")+" · turno "+s.turn+" · escudos "+s.shield.joinToString(" / "){if(it)"ativo" else "inativo"}) }
            Text(s.outcome?:if(s.joined)"Partida ativa" else "Aguardando convidado")
            MMBROptionGrid((DuelMove.entries).toList()) { move ->
                OutlinedButton(enabled=!busy&&s.joined&&s.outcome==null&&s.turn%2==current.role,onClick={execute(move.name)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(when(move){DuelMove.ATTACK->"Ataque virtual";DuelMove.DEFEND->"Defender";DuelMove.REST->"Descansar"})}
            }
        }
        OutlinedButton(enabled=!busy,onClick={
            busy=true;scope.launch{try{val ok=withContext(Dispatchers.IO){PrivateRoomClient.leave(current,gate){active.get()}};status=if(ok)"Sala encerrada." else "Encerramento não confirmado."}
            catch(e:CancellationException){throw e}catch(_:Exception){status="Encerramento remoto não confirmado; sessão expira automaticamente."}finally{clear();busy=false}}
        }, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Encerrar sala")}
    }
    OutlinedButton(onClick={clear();status="Sessão local cancelada; eventual sala remota expira."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar sessão remota")}
    standing?.let {
        Text("${it.played} partidas · ${it.points} pontos · " + (it.position?.let { n -> "${n}º lugar" } ?: "sem posição"))
    }
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status !in setOf("Endereço HTTPS inválido.","Classificação confirmada.","Estado confirmado pelo servidor.","Sala encerrada.","Classificação indisponível ou não autorizada."))
}
