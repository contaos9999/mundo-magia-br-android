package br.com.mundomagia.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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

@Composable fun LocalBackupPanel(db:LocalDatabase,onStart:()->Unit,authority:ProtectedSessionAuthority){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var password by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var destination by remember{mutableStateOf<Uri?>(null)}
    // The system file picker may recreate the screen: what was being done must survive it.
    var exporting by rememberSaveable{mutableStateOf<Boolean?>(null)}
    var portable by rememberSaveable{mutableStateOf(false)}
    var choosing by remember{mutableStateOf(false)}
    var recoverMissing by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    val messageNotice=remember{NoticeState("Nenhum backup realizado.") };var message by messageNotice
    val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        destination=uri;password="";confirmation="";busy=false
        message=if(uri==null)"Exportação cancelada" else "Destino selecionado. Informe a senha e confirme dentro do aplicativo."
    }
    val open=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        destination=uri;recoverMissing=false;password="";confirmation="";busy=false
        message=if(uri==null)"Importação cancelada" else "Arquivo selecionado. Informe a senha e confirme dentro do aplicativo."
    }
    val saving=exporting
    val step=if(saving==null)1 else if(destination==null)2 else 3
    AccessibleSectionTitle(if(saving==null)"Cópia dos perfis" else if(saving)"Guardar uma cópia" else "Trazer de volta",large=true)
    MagicProgressTrack("Passo $step de 3",step,3)
    if(saving==null){
        MagicGuidance("O que você quer fazer?",details="Exporta perfis, favoritos, treino simulado, créditos da escola, resultados dos duelos, progresso dos jogos e das quatro aventuras narradas, feitiços personalizados e preferências de treino por perfil. As partidas restauradas aparecem no histórico. Não inclui PIN, chaves, endereços BLE nem áudio. A importação padrão aceita somente perfis novos. A recuperação opcional incorpora dados ausentes; qualquer registro divergente interrompe toda a operação, sem sobrescrever dados.")
        PictureGrid(listOf(true,false)){save->
            PictureCard(if(save)"Guardar uma cópia" else "Trazer de volta",{exporting=save},!busy,note=if(save)"Salva em um arquivo" else "Abre uma cópia salva"){
                PictureTile(if(save)AdventurePicture.BOX else AdventurePicture.OPENBOOK,Modifier.fillMaxWidth().height(110.dp),moving=true)
            }
        }
    }
    if(saving!=null&&destination==null){
        MagicGuidance(if(saving)"Onde vamos guardar?" else "Onde está a cópia?")
        Button(modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),enabled=!busy,onClick={
            onStart();password="";confirmation="";busy=true
            try{if(saving)create.launch(if(portable)"mundo-magia-preferencias.mme" else "mundo-magia.mmb") else open.launch(arrayOf("application/octet-stream","*/*"))}catch(_:Exception){busy=false;message="O celular não abriu a escolha de arquivo."}
        }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text(if(saving)"Escolher onde guardar" else "Escolher o arquivo")}
        TextButton(onClick={choosing=!choosing},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(choosing)"Esconder os tipos de arquivo" else "Tipo de arquivo: "+(if(portable)"ajustes (.mme)" else "perfis (.mmb)"))}
        if(choosing)MMBRSectionCard("Tipo de arquivo"){
            AccessibleRadio("Progresso e perfis (.mmb)",!portable,!busy,{portable=false})
            AccessibleRadio("Preferências portáteis (.mme)",portable,!busy,{portable=true})
            if(portable)MagicGuidance("Guarde também os seus ajustes.",details="Complemento cifrado: áudio, acessibilidade, perfil ativo, modelo de sensibilidade, última aventura, mídia/Patrono, cenas somente virtuais e resumos históricos LAN sem chaves. Importe os perfis primeiro. Divergências recusam o complemento inteiro; as configurações atuais não serão substituídas. Reabra o aplicativo após importar.")
        }
        OutlinedButton(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy,onClick={exporting=null;portable=false;choosing=false}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Voltar um passo")}
    }
    if(saving!=null&&destination!=null){
        MagicGuidance(if(saving)"Crie uma senha e guarde bem. Sem ela, a cópia não abre." else "Digite a senha dessa cópia.")
        OutlinedTextField(value=password,onValueChange={password=it.take(128)},modifier=Modifier.fillMaxWidth(),label={Text("Senha do arquivo (mínimo 12 caracteres)")},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), shape = MMBRControlShape)
        if(saving)OutlinedTextField(value=confirmation,onValueChange={confirmation=it.take(128)},modifier=Modifier.fillMaxWidth(),label={Text("Digite a senha de novo")},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), shape = MMBRControlShape)
        if(saving&&confirmation.isNotEmpty()&&!password.startsWith(confirmation))GestureHint("As duas senhas estão diferentes.")
        if(!saving&&!portable){
            AccessibleCheckbox("Trazer de volta o que falta",recoverMissing,!busy,{recoverMissing=it})
            if(recoverMissing)MagicGuidance("Traz de volta o que foi apagado. Nada do que existe hoje será trocado.",details="Pode recuperar favoritos e feitiços anteriormente removidos. Registros existentes divergentes não serão substituídos. O backup não reativa sessões ou autorizações.")
        }
        Button(modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),enabled=!busy&&password.length>=12&&(!saving||password==confirmation),onClick={
            val uri=destination?:return@Button
            val export=saving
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
                                }?:error("O arquivo não abriu.")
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
                            }?:error("O arquivo não abriu.")
                            try{if(portableMode)PortableExperienceArchive.restore(context,db,encrypted,pass,::permitted) else checkNotNull(LocalBackup.restoreAuthorized(db,encrypted,pass,authority,security,recoverMissing=recovery))}finally{encrypted.fill(0)}
                        }
                        if(portableMode)message="Preferências portáteis conferidas: $count registros. Reabra o aplicativo para carregar as opções ausentes. Nenhuma sessão ou ranking foi reativado."
                        else{
                            message=if(recovery)"Recuperação concluída: $count perfis conferidos, sem substituir dados existentes." else "Importados "+count+" perfis, sem substituir os existentes."
                        }
                    }
                    exporting=null;portable=false // Done: back to the first question. After a refusal the same choice stays open.
                }catch(e:CancellationException){throw e}catch(_:Exception){
                    message=if(export)"Exportação não confirmada. Confira o arquivo de destino." else "Importação recusada: contexto, senha, integridade, versão ou conflito."
                }finally{pass.fill('\u0000');busy=false}
            }
        }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text(if(saving)"Guardar a cópia" else if(portable)"Trazer os ajustes" else "Trazer os perfis")}
        OutlinedButton(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy,onClick={destination=null;exporting=null;portable=false;password="";confirmation="";message="Operação cancelada."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar")}
    }
    NoticeText(message,revision=messageNotice.revision,persistent=destination!=null||busy)
}
