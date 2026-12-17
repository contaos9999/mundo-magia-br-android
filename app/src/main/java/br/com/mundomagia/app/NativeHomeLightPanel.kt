package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicReference

data class NativeHomeLight(val id:String,val name:String)
interface NativeHomeLightAccess:NativeLightPort{
    suspend fun requestAccess():Boolean
    suspend fun discover():List<NativeHomeLight>
}
@Composable fun NativeHomeLightPanel(access:NativeHomeLightAccess?,vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    AccessibleSectionTitle("Controle de iluminação pelo SDK Google Home")
    if(access==null){Text("SDK completo não configurado neste APK. Comissionamento Android e demais funções continuam disponíveis.");return}
    Text("Acesso autorizado ao ecossistema Google Home, sem Home Assistant. O SDK pode usar hub ou serviços Google; não comprova fabric própria ou transporte Matter para cada dispositivo.")
    val scope=rememberCoroutineScope()
    var session by remember{mutableStateOf<Int?>(null)}
    var devices by remember{mutableStateOf<List<NativeHomeLight>>(emptyList())}
    var selected by remember{mutableStateOf<String?>(null)}
    var pin by remember{mutableStateOf("")};var consent by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Aguardando autorização.") };var status by statusNotice
    var level by remember{mutableIntStateOf(127)}
    var operation by remember{mutableStateOf<Job?>(null)}
    val currentGrant=remember(authority){AtomicReference<ProtectedSessionAuthority.Grant?>(null)}
    fun cancelOperation(){authority.revoke(currentGrant.getAndSet(null));operation?.cancel()}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){cancelOperation();pin="";consent=false;devices=emptyList();selected=null}}
    DisposableEffect(Unit){onDispose{cancelOperation()}}
    fun run(command:NativeLightCommand?,authorize:Boolean=false){
        if(busy||!consent||pin.length!=6)return
        val pass=pin.toCharArray();val target=selected
        val desired=if(command==NativeLightCommand.LEVEL)level else null
        val accessScope=when{
            authorize->ProtectedScope.GOOGLE_HOME_ACCESS
            command==null->ProtectedScope.GOOGLE_HOME_DISCOVER
            else->NativeLightPolicy.scope(command)
        }
        val bound=when{
            authorize->protectedActionTarget("GOOGLE_HOME","ACCESS")
            command==null->protectedActionTarget("GOOGLE_HOME","DISCOVER")
            target!=null->NativeLightPolicy.target(target,command,desired)
            else->{pass.fill('\u0000');return}
        }
        pin="";consent=false;busy=true;onStopAll()
        val generation=authority.generation();session=generation
        operation=scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            var watch:AutoCloseable?=null
            try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                ensureActive()
                val issued=authority.issue(generation,accessScope,bound,verified,true)
                if(issued==null){status="Autorização recusada.";return@launch}
                grant=issued;currentGrant.set(issued)
                val job=checkNotNull(currentCoroutineContext()[Job])
                watch=authority.watchRevocation(issued,accessScope,bound){job.cancel()}
                if(watch==null){status="Autorização revogada.";return@launch}
                fun permitted()=authority.allows(issued,accessScope,bound)&&job.isActive
                if(authorize){
                    if(!authority.beginOnce(issued,accessScope,bound)||!permitted())return@launch
                    val allowed=withTimeout(120000){access.requestAccess()}
                    if(permitted())status=if(allowed)"Permissão recebida; atualize a lista com novo PIN." else "Permissão não confirmada."
                }else if(command==null){
                    if(!authority.beginOnce(issued,accessScope,bound)||!permitted())return@launch
                    val found=withTimeout(15000){access.discover()}
                    if(permitted()){devices=found;selected=null;status="Luzes acessíveis: "+devices.size}
                }else if(target!=null){
                    val result=withTimeout(15000){NativeLightPolicy.execute(access,target,command,desired,authority,issued)}
                    if(permitted())status=when(result.first){
                        NativeLightResult.BLOCKED->"Operação bloqueada ou capacidade ausente."
                        NativeLightResult.UNAVAILABLE->"Estado indisponível."
                        NativeLightResult.STATE_REPORTED->"Estado reportado: "+result.second
                        NativeLightResult.COMMAND_ACKNOWLEDGED->"Comando aceito pelo SDK; estado reportado: "+result.second+". Confira fisicamente."
                        NativeLightResult.REQUEST_UNCONFIRMED->"Solicitação não confirmada; sem repetição."
                    }
                }
            }catch(e:TimeoutCancellationException){status="Prazo encerrado; não repetir automaticamente."}
            catch(e:CancellationException){throw e}
            catch(_:Exception){status="SDK indisponível ou acesso revogado."}
            finally{
                watch?.close();authority.revoke(grant);currentGrant.compareAndSet(grant,null)
                pass.fill('\u0000');busy=false
            }
        }
    }
    MMBRSectionCard("Autorização de iluminação") {
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma operação em iluminação própria")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    MMBROptionGrid(listOf(0,1)) { action ->
        when(action) {
            0 -> { Button(enabled=!busy&&consent&&pin.length==6,onClick={run(null,true)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Autorizar dispositivos no Google Home")} }
            1 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(null)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Consultar luzes autorizadas")} }
            else -> Unit
        }
    }
    MMBROptionGrid(devices.toList()) { device -> FilterChip(selected=selected==device.id,enabled=!busy,onClick={selected=device.id},label={Text(device.name)}, shape = MMBRControlShape, colors = MMBRChoiceColors())}
    if(selected!=null){
        MMBROptionGrid((listOf(NativeLightCommand.READ,NativeLightCommand.ON,NativeLightCommand.OFF)).toList()) { command ->
            OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(command)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(when(command){NativeLightCommand.READ->"Consultar estado";NativeLightCommand.ON->"Ligar";else->"Desligar"})}
        }
        Text("Nível solicitado: "+level+" de 254")
        Slider(value=level.toFloat(),onValueChange={level=it.toInt().coerceIn(1,254)},valueRange=1f..254f,enabled=!busy)
        OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(NativeLightCommand.LEVEL)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ajustar nível com luz ligada")}
    }
    OutlinedButton(onClick={cancelOperation();pin="";consent=false;devices=emptyList();selected=null;status="Sessão local cancelada; solicitações já enviadas podem ter efeito. Remova a autorização no Google Home para revogação de conta."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar sessão local")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status !in setOf("Autorização recusada.","Autorização revogada.","Permissão não confirmada."))
}
