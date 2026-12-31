package br.com.mundomagia.app

import androidx.compose.foundation.layout.fillMaxWidth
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
    AccessibleSectionTitle("Suas lâmpadas",large=false)
    if(access==null){MagicGuidance("Este aplicativo veio sem o Google Home.",details="O controle pelo Google Home só existe no aplicativo completo. As outras lâmpadas e as cenas continuam funcionando.");return}
    MagicGuidance("Acenda a luz da sua casa com a ajuda de um adulto.",details="Acesso autorizado ao ecossistema Google Home, sem Home Assistant. O SDK pode usar hub ou serviços Google; não comprova fabric própria ou transporte Matter para cada dispositivo.")
    val scope=rememberCoroutineScope()
    var session by remember{mutableStateOf<Int?>(null)}
    var devices by remember{mutableStateOf<List<NativeHomeLight>>(emptyList())}
    var selected by remember{mutableStateOf<String?>(null)}
    var pin by remember{mutableStateOf("")};var consent by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Aguardando um adulto.") };var status by statusNotice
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
                if(watch==null){status="O pedido foi parado.";return@launch}
                fun permitted()=authority.allows(issued,accessScope,bound)&&job.isActive
                if(authorize){
                    if(!authority.beginOnce(issued,accessScope,bound)||!permitted())return@launch
                    val allowed=withTimeout(120000){access.requestAccess()}
                    if(permitted())status=if(allowed)"Pronto! Agora digite o PIN e toque em Ver minhas lâmpadas." else "O Google Home não confirmou a permissão."
                }else if(command==null){
                    if(!authority.beginOnce(issued,accessScope,bound)||!permitted())return@launch
                    val found=withTimeout(15000){access.discover()}
                    if(permitted()){devices=found;selected=null;status=if(devices.isEmpty())"Não achei lâmpadas. Confira no aplicativo Google Home." else "Lâmpadas encontradas: "+devices.size}
                }else if(target!=null){
                    val result=withTimeout(15000){NativeLightPolicy.execute(access,target,command,desired,authority,issued)}
                    if(permitted())status=when(result.first){
                        NativeLightResult.BLOCKED->"Esta lâmpada não aceita esse pedido."
                        NativeLightResult.UNAVAILABLE->"A lâmpada não respondeu."
                        NativeLightResult.STATE_REPORTED->"A lâmpada diz: "+result.second
                        NativeLightResult.COMMAND_ACKNOWLEDGED->"Pedido enviado. A lâmpada diz: "+result.second+". Olhe se ela mudou."
                        NativeLightResult.REQUEST_UNCONFIRMED->"Não sei se funcionou. Olhe a lâmpada antes de tentar de novo."
                    }
                }
            }catch(e:TimeoutCancellationException){status="Demorou demais. Olhe a lâmpada antes de tentar de novo."}
            catch(e:CancellationException){throw e}
            catch(_:Exception){status="O Google Home não respondeu ou perdeu a permissão."}
            finally{
                watch?.close();authority.revoke(grant);currentGrant.compareAndSet(grant,null)
                pass.fill('\u0000');busy=false
            }
        }
    }
    MMBRSectionCard("Um adulto autoriza") {
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(),modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma vez: a lâmpada é nossa")}, shape = MMBRControlShape, colors = mmbrChoiceColors())
    }
    MMBROptionGrid(listOf(0,1)) { action ->
        when(action) {
            0 -> { Button(enabled=!busy&&consent&&pin.length==6,onClick={run(null,true)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Ligar ao Google Home")} }
            1 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(null)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Ver minhas lâmpadas")} }
            else -> Unit
        }
    }
    PictureGrid(devices) { device -> PictureCard(device.name,{selected=device.id},!busy,highlighted=selected==device.id,chosen=selected==device.id){HomePicture(HomeDrawing.LAMP)} }
    if(selected!=null){
        MMBROptionGrid((listOf(NativeLightCommand.READ,NativeLightCommand.ON,NativeLightCommand.OFF)).toList()) { command ->
            OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(command)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text(when(command){NativeLightCommand.READ->"Ver como está";NativeLightCommand.ON->"Acender";else->"Apagar"})}
        }
        Text("Força da luz: "+level*100/254+"%")
        Slider(value=level.toFloat(),onValueChange={level=it.toInt().coerceIn(1,254)},valueRange=1f..254f,enabled=!busy)
        OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(NativeLightCommand.LEVEL)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Mudar a força da luz")}
    }
    OutlinedButton(onClick={cancelOperation();pin="";consent=false;devices=emptyList();selected=null;status="Cancelado. Um pedido já enviado ainda pode acontecer."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}
