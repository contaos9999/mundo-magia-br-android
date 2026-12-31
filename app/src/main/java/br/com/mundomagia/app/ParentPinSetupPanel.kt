package br.com.mundomagia.app

import androidx.compose.foundation.text.KeyboardOptions
import br.com.mundomagia.domain.AudioSafetyPolicy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*

/** Initial enrollment does not require a BLE device or authorize any session. */
@Composable internal fun ParentPinSetupPanel(vault:ParentPinVault,onStopAll:()->Unit){
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    var enrolled by remember(vault){mutableStateOf(vault.enrolled())}
    var pin by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var changing by remember{mutableStateOf(false)}
    var audioEditing by remember{mutableStateOf(false)}
    var audioLimit by remember(vault){mutableIntStateOf(vault.audioCeiling())}
    var audioDraft by remember(vault){mutableIntStateOf(vault.audioCeiling())}
    var audioPin by remember{mutableStateOf("")}
    var currentPin by remember{mutableStateOf("")}
    var replacement by remember{mutableStateOf("")}
    var replacementConfirmation by remember{mutableStateOf("")}
    val statusNotice=remember{NoticeState(if(enrolled)"PIN do responsável configurado." else "Configure o PIN antes de usar as funções protegidas.") };var status by statusNotice
    MagicGuidance("Esta parte é para um adulto.",details="Cadastro inicial local, sem Bluetooth. O PIN nunca libera automaticamente uma ação ou equipamento.")
    MMBRSectionCard("Parada de emergência"){
        Row(Modifier.fillMaxWidth(),Arrangement.spacedBy(12.dp),Alignment.CenterVertically){
            Canvas(Modifier.size(56.dp).clearAndSetSemantics{}){drawCircle(Color(0xFFD9363E));val a=size.minDimension*.3f;drawRect(Color.White,Offset(center.x-a/2,center.y-a/2),androidx.compose.ui.geometry.Size(a,a))}
            Text("O botão vermelho, no alto da tela, para tudo na hora. Não pede senha.",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
        }
        GuardianNote("O ícone vermelho no canto superior direito encerra as sessões, interrompe os efeitos locais, revoga as autorizações e cancela as programações residenciais. O acionamento é imediato, sem PIN ou confirmação. Confira se os efeitos físicos cessaram: um comando já enviado a um equipamento pode não ser reversível.")
    }
    AccessibleSectionTitle(if(enrolled)"Seu PIN" else "Crie o PIN",large=false)
    if(!enrolled)MagicGuidance("São seis números que só o adulto sabe.",details="O PIN é pedido antes de qualquer ação em aparelhos reais. Escolha números que não sejam uma data da família.")
    if(!enrolled){
        MMBRSectionCard(null) {
        OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Novo PIN do responsável")},
            singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth().testTag("parentSetupPin"), shape = MMBRControlShape)
        OutlinedTextField(confirmation,{confirmation=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Confirmar novo PIN")},
            singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth().testTag("parentSetupConfirmation"), shape = MMBRControlShape)
        }
        Button(enabled=!busy&&pin.length==6&&confirmation.length==6,onClick={
            val first=pin.toCharArray();val second=confirmation.toCharArray()
            pin="";confirmation="";busy=true;onStopAll()
            scope.launch{
                try{
                    val saved=withContext(Dispatchers.IO){vault.enroll(first,second)}
                    enrolled=vault.enrolled()
                    status=if(saved)"PIN do responsável configurado." else if(enrolled)"PIN já cadastrado. Nenhuma alteração realizada." else "PIN recusado. Confira os dois campos."
                }catch(e:CancellationException){throw e}
                catch(_:Exception){status="Armazenamento protegido indisponível. Nenhuma autorização concedida."}
                finally{first.fill('\u0000');second.fill('\u0000');busy=false}
            }
        }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Cadastrar PIN do responsável")}
    }else{
        OutlinedButton(enabled=!busy,onClick={
            changing=!changing;currentPin="";replacement="";replacementConfirmation="";audioEditing=false;audioPin=""
        }, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text(if(changing)"Cancelar alteração" else "Alterar PIN do responsável")}
        if(changing){
            OutlinedTextField(currentPin,{currentPin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN atual")},
                singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth().testTag("parentChangeCurrent"), shape = MMBRControlShape)
            OutlinedTextField(replacement,{replacement=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Novo PIN")},
                singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth().testTag("parentChangeNew"), shape = MMBRControlShape)
            OutlinedTextField(replacementConfirmation,{replacementConfirmation=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Confirmar novo PIN")},
                singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth().testTag("parentChangeConfirmation"), shape = MMBRControlShape)
            MagicGuidance("Para trocar a senha, um adulto precisa da senha atual.",details="A alteração exige o PIN atual e revoga as programações residenciais existentes.")
            Button(enabled=!busy&&currentPin.length==6&&replacement.length==6&&replacementConfirmation.length==6,onClick={
                if(currentPin==replacement){
                    status="O novo PIN deve ser diferente do PIN atual. Nenhuma alteração realizada."
                    return@Button
                }
                if(replacement!=replacementConfirmation){
                    status="Os campos do novo PIN não coincidem. Nenhuma alteração realizada."
                    return@Button
                }
                val old=currentPin.toCharArray();val next=replacement.toCharArray();val confirm=replacementConfirmation.toCharArray()
                currentPin="";replacement="";replacementConfirmation="";busy=true
                onStopAll()
                scope.launch{
                    try{
                        val saved=withContext(Dispatchers.IO){
                            vault.change(old,next,confirm){
                                LightingScheduleVault(context).revoke()
                                true
                            }
                        }
                        status=if(saved)"PIN alterado. Autorize novamente cada operação." else "Alteração não confirmada. Confira os campos e o bloqueio temporário."
                        if(saved)changing=false
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){status="Alteração não confirmada. Verifique o armazenamento protegido."}
                    finally{
                        old.fill('\u0000');next.fill('\u0000');confirm.fill('\u0000')
                        onStopAll()
                        busy=false
                    }
                }
            }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Confirmar alteração do PIN")}
            NoticeText(status,revision=statusNotice.revision,persistent=busy,modifier=Modifier.testTag("parentChangeStatus"))
        }
        MMBRSectionCard("Altura do som") {
        MagicProgressTrack("Som até $audioLimit%",audioLimit,AudioSafetyPolicy.MAX_PERCENT)
        MagicGuidance("Escolha a altura máxima dos sons do aplicativo.",details="Não altera o volume do aparelho nem autoriza volume da varinha ou da TV.")
        OutlinedButton(enabled=!busy&&!changing,onClick={
            audioEditing=!audioEditing;audioDraft=audioLimit;audioPin=""
        }, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text(if(audioEditing)"Cancelar ajuste de áudio" else "Ajustar limite de áudio")}
        }
        if(audioEditing){
            Text("Novo limite: $audioDraft%")
            Slider(value=audioDraft.toFloat(),onValueChange={audioDraft=it.toInt().coerceIn(0,AudioSafetyPolicy.MAX_PERCENT)},
                valueRange=0f..AudioSafetyPolicy.MAX_PERCENT.toFloat(),steps=AudioSafetyPolicy.MAX_PERCENT-1,enabled=!busy,modifier=Modifier.testTag("parentAudioLimit"))
            OutlinedTextField(audioPin,{audioPin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},
                singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth().testTag("parentAudioPin"), shape = MMBRControlShape)
            Button(enabled=!busy&&audioPin.length==6,onClick={
                val pass=audioPin.toCharArray();val requested=audioDraft
                audioPin="";busy=true;onStopAll()
                scope.launch{
                    try{
                        val saved=withContext(Dispatchers.IO){vault.setAudioCeiling(pass,requested)}
                        audioLimit=vault.audioCeiling()
                        status=if(saved)"Limite de áudio atualizado." else "Ajuste de áudio recusado."
                        if(saved)audioEditing=false
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){status="Ajuste de áudio não confirmado."}
                    finally{pass.fill('\u0000');onStopAll();busy=false}
                }
            }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Confirmar limite de áudio")}
        }
    }
    if(!changing)NoticeText(status,revision=statusNotice.revision,persistent=busy)
    MagicGuidance("Guarde bem a senha. Sem ela, não dá para recuperar.",details="Use o PIN em cada sessão ou operação protegida. Não há recuperação sem o PIN atual.")
}
