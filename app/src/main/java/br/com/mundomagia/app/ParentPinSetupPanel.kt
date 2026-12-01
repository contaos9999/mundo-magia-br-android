package br.com.mundomagia.app

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*

/** Initial enrollment does not require a BLE device or authorize any session. */
@Composable internal fun ParentPinSetupPanel(vault:ParentPinVault,onStopAll:()->Unit){
    val scope=rememberCoroutineScope()
    var enrolled by remember(vault){mutableStateOf(vault.enrolled())}
    var pin by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf(if(enrolled)"PIN do responsável configurado." else "Configure o PIN antes de usar as funções protegidas.")}
    AccessibleSectionTitle("Controle do responsável",large=true)
    Text("Cadastro inicial local, sem Bluetooth. O PIN nunca libera automaticamente uma ação ou equipamento.")
    if(!enrolled){
        OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Novo PIN do responsável")},
            singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.testTag("parentSetupPin"))
        OutlinedTextField(confirmation,{confirmation=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Confirmar novo PIN")},
            singleLine=true,enabled=!busy,visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.testTag("parentSetupConfirmation"))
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
        }){Text("Cadastrar PIN do responsável")}
    }
    Text(status)
    Text("Use o PIN em cada sessão ou operação protegida. A recuperação ou troca de PIN não está disponível neste painel.")
}
