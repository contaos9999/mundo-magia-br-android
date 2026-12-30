package br.com.mundomagia.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

@Composable fun LocalBackupPanel(db:LocalDatabase,onRestored:()->Unit,onStart:()->Unit,authority:ProtectedSessionAuthority){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var password by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var destination by remember{mutableStateOf<Uri?>(null)}
    var exporting by remember{mutableStateOf(false)}
    var portable by remember{mutableStateOf(false)}
    var recoverMissing by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    val messageNotice=remember{NoticeState("Nenhum backup realizado.") };var message by messageNotice
    val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        destination=uri;exporting=true;password="";confirmation="";busy=false
        message=if(uri==null)"Exportação cancelada" else "Destino selecionado. Informe a senha e confirme dentro do aplicativo."
    }
    val open=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        destination=uri;exporting=false;recoverMissing=false;password="";confirmation="";busy=false
        message=if(uri==null)"Importação cancelada" else "Arquivo selecionado. Informe a senha e confirme dentro do aplicativo."
    }
    AccessibleSectionTitle("Backup local cifrado",large=true)
    MagicGuidance("Guarde uma cópia da sua magia.",details="Exporta perfis, favoritos, treino simulado, créditos da escola, resultados dos duelos, progresso dos jogos e das quatro aventuras narradas, feitiços personalizados e preferências de treino por perfil. As partidas restauradas aparecem no histórico. Não inclui PIN, chaves, endereços BLE nem áudio. A importação padrão aceita somente perfis novos. A recuperação opcional incorpora dados ausentes; qualquer registro divergente interrompe toda a operação, sem sobrescrever dados.")
    MMBRSectionCard("Tipo de arquivo"){
        AccessibleRadio("Progresso e perfis (.mmb)",!portable,!busy&&destination==null,{portable=false})
        AccessibleRadio("Preferências portáteis (.mme)",portable,!busy&&destination==null,{portable=true})
        if(portable)MagicGuidance("Guarde também os seus ajustes.",details="Complemento cifrado: áudio, acessibilidade, perfil ativo, modelo de sensibilidade, última aventura, mídia/Patrono, cenas somente virtuais e resumos históricos LAN sem chaves. Importe os perfis primeiro. Divergências recusam o complemento inteiro; as configurações atuais não serão substituídas. Reabra o aplicativo após importar.")
    }
    MMBRSectionCard("Exportação e restauração") {
    Button(modifier=Modifier.heightIn(min=48.dp),enabled=!busy,onClick={
        onStart();destination=null;password="";confirmation="";busy=true
        try{create.launch(if(portable)"mundo-magia-preferencias.mme" else "mundo-magia.mmb")}catch(_:Exception){busy=false;message="Seletor indisponível"}
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Escolher destino do backup")}
    OutlinedButton(modifier=Modifier.heightIn(min=48.dp),enabled=!busy,onClick={
        onStart();destination=null;password="";confirmation="";busy=true
        try{open.launch(arrayOf("application/octet-stream","*/*"))}catch(_:Exception){busy=false;message="Seletor indisponível"}
    }, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Escolher arquivo para importar")}
    }
    if(destination!=null){
        MMBRSectionCard("Senha do arquivo") {
        if(!exporting&&!portable){
            MMBRSectionCard("Modo de importação"){
                FilterChip(selected=recoverMissing,enabled=!busy,onClick={recoverMissing=!recoverMissing},label={Text("Recuperar registros faltantes")})
                if(recoverMissing)MagicGuidance("Traga de volta o que foi apagado. Nada do que existe hoje será trocado.",details="Pode recuperar favoritos e feitiços anteriormente removidos. Registros existentes divergentes não serão substituídos. O backup não reativa sessões ou autorizações.")
            }
        }
        OutlinedTextField(value=password,onValueChange={password=it.take(128)},label={Text("Senha do arquivo (mínimo 12 caracteres)")},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), shape = MMBRControlShape)
        if(exporting)OutlinedTextField(value=confirmation,onValueChange={confirmation=it.take(128)},label={Text("Confirmar senha para exportar")},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), shape = MMBRControlShape)
        }
        Button(modifier=Modifier.heightIn(min=48.dp),enabled=!busy&&password.length>=12&&(!exporting||password==confirmation),onClick={
            val uri=destination?:return@Button
            val export=exporting
            val portableMode=portable
            val recovery=!export&&!portableMode&&recoverMissing
            val pass=password.toCharArray()
            password="";confirmation="";destination=null;busy=true
            onStart()
            val security=authority.securityContext()
            fun permitted()=authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY
            scope.launch{
                try{
                    if(export){
                        withContext(Dispatchers.IO){
                            check(permitted())
                            val encrypted=if(portableMode)PortableExperienceArchive.export(context,db,pass,::permitted)
                            else {
                                check(LocalUpgrade.migrateAuthorized(context,db,ProfilePracticeStore(context),authority,security))
                                checkNotNull(LocalBackup.exportAuthorized(db,pass,authority,security))
                            }
                            try{
                                check(permitted())
                                context.contentResolver.openOutputStream(uri,"wt")?.use{
                                    check(permitted());it.write(encrypted);it.flush()
                                }?:error("Arquivo indisponível")
                                check(permitted())
                            }finally{encrypted.fill(0)}
                        }
                        message=if(portableMode)"Preferências cifradas salvas. Guarde junto ao backup de progresso, com a senha separada." else "Backup cifrado salvo. Guarde a senha separadamente."
                    }else{
                        val count=withContext(Dispatchers.IO){
                            check(permitted())
                            val encrypted=context.contentResolver.openInputStream(uri)?.use{input->
                                val out=ByteArrayOutputStream();val buf=ByteArray(8192)
                                try{while(true){check(permitted());val n=input.read(buf);if(n<0)break;require(out.size()+n<=BackupCipher.MAX_FILE);out.write(buf,0,n)}
                                    out.toByteArray()
                                }finally{buf.fill(0)}
                            }?:error("Arquivo indisponível")
                            try{if(portableMode)PortableExperienceArchive.restore(context,db,encrypted,pass,::permitted) else checkNotNull(LocalBackup.restoreAuthorized(db,encrypted,pass,authority,security,recoverMissing=recovery))}finally{encrypted.fill(0)}
                        }
                        if(portableMode)message="Preferências portáteis conferidas: $count registros. Reabra o aplicativo para carregar as opções ausentes. Nenhuma sessão ou ranking foi reativado."
                        else{
                            onRestored();message=if(recovery)"Recuperação concluída: $count perfis conferidos, sem substituir dados existentes." else "Importados "+count+" perfis, sem substituir os existentes."
                        }
                    }
                }catch(e:CancellationException){throw e}catch(_:Exception){
                    message=if(export)"Exportação não confirmada. Confira o arquivo de destino." else "Importação recusada: contexto, senha, integridade, versão ou conflito."
                }finally{pass.fill('\u0000');busy=false}
            }
        }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text(if(exporting)"Exportar backup protegido" else if(portable)"Importar preferências ausentes" else if(recoverMissing)"Recuperar registros faltantes" else "Importar perfis sem sobrescrever")}
        OutlinedButton(modifier=Modifier.heightIn(min=48.dp),enabled=!busy,onClick={destination=null;password="";confirmation="";message="Operação cancelada."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar backup")}
    }
    NoticeText(message,revision=messageNotice.revision,persistent=destination!=null||busy)
}
