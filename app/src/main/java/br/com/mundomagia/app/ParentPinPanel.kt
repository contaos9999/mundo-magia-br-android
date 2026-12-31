package br.com.mundomagia.app
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import br.com.mundomagia.domain.ProtectedSessionAuthority

@Composable fun ParentPinPanel(lab:CasterLab,vault:ParentPinVault,duel:ProtectedSessionAuthority.Grant?=null) {
    var enrolled by remember(vault){mutableStateOf(vault.enrolled())}
    var pin by remember(lab.connectionToken){mutableStateOf("")}
    var confirm by remember(lab.connectionToken){mutableStateOf("")}
    var working by remember{mutableStateOf(false)}
    val messageNotice=remember{NoticeState("Um adulto digita o PIN para usar a varinha.")};var message by messageNotice
    val scope=rememberCoroutineScope()
    Text("Controle do responsável",style=MaterialTheme.typography.titleLarge)
    if(lab.authorized) {
        MMBRSectionCard("Tudo liberado") { Text("Pode usar por até cinco minutos.") }
        OutlinedButton(onClick={lab.revoke()}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Parar e desconectar")}
        return
    }
    if(!enrolled)MagicGuidance("Peça a um adulto para criar a senha de seis números.",details="Crie um PIN de seis dígitos. A configuração inicial deve ser realizada pelo responsável.")
    OutlinedTextField(value=pin,onValueChange={pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),enabled=!working, shape = MMBRControlShape,modifier=androidx.compose.ui.Modifier.fillMaxWidth())
    if(!enrolled)OutlinedTextField(value=confirm,onValueChange={confirm=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Confirmar PIN")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),enabled=!working, shape = MMBRControlShape,modifier=androidx.compose.ui.Modifier.fillMaxWidth())
    Button(enabled=!working&&pin.length==6&&(enrolled||confirm.length==6),onClick={
        val first=pin.toCharArray();val second=confirm.toCharArray();pin="";confirm="";working=true
        val token=lab.connectionToken; val expected=lab.authorizationContext(); val creating=!enrolled
        scope.launch {
            try {
                val ok=withContext(Dispatchers.IO){if(creating)vault.enroll(first,second) else vault.verify(first)}
                enrolled=vault.enrolled()
                if(ok && creating)message="PIN criado. Digite de novo para liberar."
                else if(ok && lab.grant(token,true,expected,duel))message="Liberado! Pode usar a varinha."
                else if(ok)message="O PIN está certo, mas a varinha não está conectada."
                else message="O PIN não confere. Espere um pouco e tente de novo."
            }catch(e:CancellationException){throw e}catch(_:Exception){message="Não deu para conferir o PIN. Nada foi liberado."}finally{first.fill('\u0000');second.fill('\u0000');working=false}
        }
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text(if(enrolled)"Liberar com o PIN" else "Criar PIN")}
    NoticeText(message,revision=messageNotice.revision,persistent=working)
}
