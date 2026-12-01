package br.com.mundomagia.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import br.com.mundomagia.domain.BackupCipher
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

@Composable fun LocalBackupPanel(db:LocalDatabase,onRestored:()->Unit,onStart:()->Unit){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var password by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var pending:CharArray? by remember{mutableStateOf(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("Nenhum backup realizado.")}
    DisposableEffect(Unit){onDispose{pending?.fill('\u0000')}}
    val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        val pass=pending;pending=null
        if(uri==null||pass==null){pass?.fill('\u0000');busy=false;message="Exportação cancelada"}
        else scope.launch{
            try{
                withContext(Dispatchers.IO){
                    AdventureProgress.migrateLegacy(context,db)
                    ProfilePracticeRepository(db,ProfilePracticeStore(context)).migrateAll()
                    val encrypted=LocalBackup.export(db,pass)
                    try{context.contentResolver.openOutputStream(uri,"wt")?.use{it.write(encrypted)}?:error("Arquivo indisponível")}finally{encrypted.fill(0)}
                }
                message="Backup cifrado salvo. Guarde a senha separadamente."
            }catch(e:CancellationException){throw e}catch(_:Exception){message="Falha ao exportar backup"}finally{pass.fill('\u0000');busy=false}
        }
    }
    val open=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val pass=pending;pending=null
        if(uri==null||pass==null){pass?.fill('\u0000');busy=false;message="Importação cancelada"}
        else scope.launch{
            try{
                val count=withContext(Dispatchers.IO){
                    val encrypted=context.contentResolver.openInputStream(uri)?.use{input->
                        val out=ByteArrayOutputStream();val buf=ByteArray(8192)
                        while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=BackupCipher.MAX_FILE);out.write(buf,0,n)}
                        out.toByteArray()
                    }?:error("Arquivo indisponível")
                    try{LocalBackup.restore(db,encrypted,pass)}finally{encrypted.fill(0)}
                }
                onRestored();message="Importados "+count+" perfis, sem substituir os existentes."
            }catch(e:CancellationException){throw e}catch(_:Exception){message="Importação recusada: senha, integridade, versão ou conflito. Dados existentes preservados."}finally{pass.fill('\u0000');busy=false}
        }
    }
    AccessibleSectionTitle("Backup local cifrado",large=true)
    Text("Exporta perfis, favoritos, treino simulado, créditos da escola, resultados dos duelos, progresso dos jogos e das quatro aventuras narradas, feitiços personalizados e preferências de treino por perfil. Não inclui PIN, chaves, endereços BLE nem áudio. Importa somente perfis novos; se houver conflito, não altera o banco.")
    OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("Senha do arquivo (mínimo 12 caracteres)")},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
    OutlinedTextField(value=confirmation,onValueChange={confirmation=it.take(128)},label={Text("Confirmar senha para exportar")},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
    Button(enabled=!busy&&password.length>=12&&password==confirmation,onClick={onStart();pending=password.toCharArray();password="";confirmation="";busy=true;try{create.launch("mundo-magia.mmb")}catch(_:Exception){pending?.fill('\u0000');pending=null;busy=false;message="Seletor indisponível"}}){Text("Exportar backup protegido")}
    OutlinedButton(enabled=!busy&&password.length>=12,onClick={onStart();pending=password.toCharArray();password="";confirmation="";busy=true;try{open.launch(arrayOf("application/octet-stream","*/*"))}catch(_:Exception){pending?.fill('\u0000');pending=null;busy=false;message="Seletor indisponível"}}){Text("Importar perfis sem sobrescrever")}
    Text(message)
}
