package br.com.mundomagia.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.json.JSONObject

/**
 * Isolated personal laboratory. Uses canonical recognizer, consumer, receipt,
 * authority and Android production player. No physical dispatch or network.
 * Digital observation does not measure acoustic onset or physical vibration.
 */
class Homologation62Activity : ComponentActivity() {
    private val profile="homolog62-fixture"
    private val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private var player:LocalSpeechLab?=null
    private var task:Job?=null
    private var busy by mutableStateOf(false)
    private var spellReady by mutableStateOf(false)
    private var narrationReady by mutableStateOf(false)
    private var status by mutableStateOf("Importe os dois ZIPs privados. Ative o modo avião e desligue o Wi-Fi.")
    private var currentId by mutableStateOf<String?>(null)
    private var report by mutableStateOf("")
    private var reviewText by mutableStateOf("")
    private var reviewIndex by mutableIntStateOf(0)
    private var reviewAvailable by mutableStateOf(false)
    private var reviewCanAnswer by mutableStateOf(false)
    private var reviewKeys:List<String> = emptyList()
    private val lines=mutableListOf<String>()
    private val reviews=linkedMapOf<String,String>()
    private val resumePrefs get()=getSharedPreferences("resume7608646913",Context.MODE_PRIVATE)
    private val priorKeys by lazy { assets.open("homolog62/owner-confirmed-47.txt").bufferedReader().use{it.readLines().toSet()}.also{check(it.size==47)} }
    private var resumeMode=false
    private val directory get()=File(filesDir,"homolog62-narration")
    private val spellPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) importFile(uri,false)
    }
    private val narrationPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null) importFile(uri,true)
    }

    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        authority.bindProfile(profile)
        setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Text("Mundo Magia BR",style=MaterialTheme.typography.headlineMedium)
                    Text("Homologação privada · Catálogo 62 · API "+Build.VERSION.SDK_INT)
                    Text(status)
                    Button(enabled=!busy,onClick={spellPicker.launch(arrayOf("*/*"))}){
                        Text(if(spellReady)"Biblioteca 62 verificada (reimportar)" else "Importar ZIP dos 62 sons")
                    }
                    Button(enabled=!busy,onClick={narrationPicker.launch(arrayOf("*/*"))}){
                        Text(if(narrationReady)"Narração 275 verificada (reimportar)" else "Importar ZIP das 275 narrações")
                    }
                    Button(enabled=!busy&&narrationReady,onClick={resumeNarrations()}){
                        Text("Retomar somente narrações pendentes")
                    }
                    Text("62 gestos e 47 narrações anteriores preservados. As novas conclusões são salvas a cada clipe.")
                    OutlinedButton(enabled=busy,onClick={task?.cancel();player?.stop()}){
                        Text("Interromper")
                    }
                    currentId?.let{CanonicalSpellVisualFeedback(it)}
                    if(reviewAvailable){
                        Text("Revisão auditiva das 86 novas narrações",style=MaterialTheme.typography.titleMedium)
                        Text("Revisadas: "+reviews.size+"/86")
                        if(reviewText.isNotEmpty())Text(reviewText)
                        Button(enabled=!busy&&reviewIndex<reviewKeys.size,onClick={listenReview()}){
                            Text("Ouvir narração seguinte")
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(enabled=!busy&&reviewCanAnswer,onClick={recordReview("OK")}){
                                Text("Correta")
                            }
                            OutlinedButton(enabled=!busy&&reviewCanAnswer,onClick={recordReview("REVISAR")}){
                                Text("Revisar")
                            }
                        }
                    }
                    OutlinedButton(enabled=!busy&&report.isNotEmpty(),onClick={
                        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("MMBR62 homologação",report))
                    }){Text("Copiar relatório")}
                    if(report.isNotEmpty())Text(report)
                    Text("O teste mede retorno e avanço digital. Onset acústico, vibração sentida e experiência visual exigem confirmação independente.")
                }
            }
        }
    }

    override fun onPause(){
        super.onPause()
        if(busy){task?.cancel();player?.stop()}
    }

    override fun onDestroy(){
        task?.cancel();player?.close();player=null
        super.onDestroy()
    }

    private fun offline():Boolean {
        val network=getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return Settings.Global.getInt(contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==1&&network.activeNetwork==null
    }
    private fun requireOffline(){check(offline()){ "Modo avião com rede indisponível é obrigatório." }}
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}

    private fun importFile(uri:Uri,narration:Boolean){
        if(busy)return
        busy=true
        task=lifecycleScope.launch {
            try{
                val ok=withContext(Dispatchers.IO){
                    val input=checkNotNull(contentResolver.openInputStream(uri))
                    if(narration){input.use{installNarration(it)};true}
                    else input.use{PrivateSpellAudioLibrary(this@Homologation62Activity).install(it)}
                }
                check(ok)
                if(narration)narrationReady=true else spellReady=true
                status="Arquivo privado autenticado."
            }catch(e:CancellationException){throw e}
            catch(e:Exception){status="Importação recusada: "+(e.message?:"arquivo inválido")}
            finally{busy=false}
        }
    }

    private fun installNarration(input:java.io.InputStream){
        val temp=File.createTempFile("narration-",".zip",cacheDir)
        val stage=File.createTempFile("narration-",".stage",filesDir).also{check(it.delete()&&it.mkdir())}
        try{
            temp.outputStream().use{out->
                val buf=ByteArray(8192);var total=0L
                while(true){val n=input.read(buf);if(n<0)break;total+=n;require(total<=16L*1024*1024);out.write(buf,0,n)}
            }
            check(sha(temp.readBytes())=="216eb951bb6d94aaf300836eeda9f5a47de82992b9a714d4c3776dba0a28372b")
            val expected=NarrationContent.texts().values.map(NarrationContent::key).toSet()
            check(expected.size==275)
            ZipFile(temp).use{z->
                val inventory=z.getInputStream(checkNotNull(z.getEntry("assets/narration/inventory.txt"))).bufferedReader().use{it.readLines()}
                check(inventory.size==275&&inventory.toSet()==expected)
                val provenance=z.getInputStream(checkNotNull(z.getEntry("narration-provenance.json"))).bufferedReader().use{JSONObject(it.readText())}
                val clips=provenance.getJSONObject("clips")
                val new=mutableListOf<String>()
                for(key in inventory){
                    val meta=clips.getJSONObject(key)
                    val bytes=z.getInputStream(checkNotNull(z.getEntry("assets/narration/"+key+".ogg"))).use{it.readBytes()}
                    check(bytes.size in 4..2_000_000&&bytes.copyOfRange(0,4).contentEquals(byteArrayOf(79,103,103,83))&&sha(bytes)==meta.getString("sha256"))
                    File(stage,key+".ogg").writeBytes(bytes)
                    if(meta.optString("origin").startsWith("Piper"))new+=key
                }
                check(new.size==86)
                File(stage,"inventory.txt").writeText(inventory.joinToString("\n",postfix="\n"))
                File(stage,"review.txt").writeText(new.joinToString("\n",postfix="\n"))
            }
            val previous=File(filesDir,"homolog62-narration.previous")
            check(!previous.exists()||previous.deleteRecursively())
            if(directory.exists())check(directory.renameTo(previous))
            if(!stage.renameTo(directory)){if(previous.exists())check(previous.renameTo(directory));error("Falha de armazenamento privado")}
            if(previous.exists())previous.deleteRecursively()
        }finally{temp.delete();if(stage.exists())stage.deleteRecursively()}
    }

    private fun resumeNarrations(){
        if(busy)return
        resumeMode=true;busy=true;reviewAvailable=false;reviewCanAnswer=false;reviewText="";reviewIndex=0;reviews.clear()
        lines.clear()
        lines+="MMBR62 retomada seletiva API "+Build.VERSION.SDK_INT+"; package="+packageName
        lines+="evidencia_anterior=Issue #2 7608646913; 62 gestos e 47 narracoes reportados pelo titular; nao repetidos"
        task=lifecycleScope.launch{
            try{
                requireOffline();check(narrationReady)
                val texts=NarrationContent.texts().values.associateBy(NarrationContent::key)
                check(texts.size==275&&texts.keys.containsAll(priorKeys))
                val saved=resumePrefs.getStringSet("completed",emptySet()).orEmpty().toMutableSet()
                check(texts.keys.containsAll(saved)&&saved.intersect(priorKeys).isEmpty())
                for(key in priorKeys)lines+="NARRACAO_HERDADA "+key+" OK_REPORTADO"
                for(key in saved)lines+="NARRACAO "+key+" OK_SALVO_LOCAL"
                publish()
                player?.close();authority.bindProfile(profile)
                val lab=LocalSpeechLab(this@Homologation62Activity,authority,directory)
                player=lab;lab.applyPreferences(LocalPreferences(sound=true))
                check(ParentPinVault(this@Homologation62Activity).audioCeiling()>0){"Áudio bloqueado pelo limite parental"}
                for((key,text) in texts){
                    if(key in priorKeys||key in saved)continue
                    requireOffline();status="Narração "+(priorKeys.size+saved.size+1)+"/275"
                    playNarration(lab,text)
                    saved.add(key)
                    check(resumePrefs.edit().putStringSet("completed",saved.toSet()).commit()){"Falha ao salvar progresso"}
                    lines+="NARRACAO "+key+" OK";publish()
                }
                check(priorKeys.size+saved.size==275)
                lines+="NARRACOES_DIGITAIS_CONSOLIDADAS=275/275; HERDADAS=47; RETOMADA="+saved.size
                val allReview=directory.resolve("review.txt").readLines()
                check(allReview.size==86&&allReview.distinct().size==86&&texts.keys.containsAll(allReview))
                for(key in allReview){
                    val verdict=resumePrefs.getString("review_"+key,null)
                    if(verdict=="OK"||verdict=="REVISAR"){reviews[key]=verdict;lines+="REVISAO "+key+" "+verdict}
                }
                reviewKeys=allReview.filterNot{it in reviews}
                reviewAvailable=true
                lines+="LATENCIA_ACUSTICA=PENDENTE; VIBRACAO_FISICA=PENDENTE; UI_PRODUCAO=PENDENTE; CERTIFICADO=NAO"
                status="Reprodução concluída. Revise as narrações novas ou copie o relatório."
            }catch(e:CancellationException){lines+="INTERROMPIDO_COM_PROGRESSO_SALVO";status="Retome sem repetir clipes concluídos.";throw e}
            catch(e:Exception){lines+="FALHA: "+(e.message?:e.javaClass.simpleName);status="Copie o relatório e retome os itens restantes."}
            finally{player?.stop();busy=false;publish()}
        }
    }

    private fun startCampaign(){
        if(busy)return
        busy=true;reviewAvailable=false;reviewCanAnswer=false;reviewText="";reviewIndex=0;reviews.clear()
        lines.clear()
        lines+="MMBR62 homologação integrada · API "+Build.VERSION.SDK_INT
        lines+="candidate_base=c8219b57b1f3c4d8040d9faa4ce65b63c7450e24; package="+packageName
        lines+="gestos=fixtures do reconhecedor real; captura_acustica=NAO_EXECUTADA"
        publish()
        task=lifecycleScope.launch{
            try{
                requireOffline()
                check(spellReady&&narrationReady)
                player?.close()
                authority.bindProfile(profile)
                val lab=LocalSpeechLab(this@Homologation62Activity,authority,directory)
                player=lab
                lab.applyPreferences(LocalPreferences(sound=true))
                check(ParentPinVault(this@Homologation62Activity).audioCeiling()>0){"Áudio bloqueado pelo limite parental"}
                val timings=mutableListOf<Long>();val progress=mutableListOf<Long>()
                for(record in CanonicalSpell62.records){
                    requireOffline()
                    val id=record.spell.id
                    status="Gesto integrado "+(timings.size+1)+"/62: "+id
                    val before=lab.lastSpellPlayback?.count?:0L
                    val e=admit(lab,id)?:error("Gesto não admitido: "+id)
                    val receipt=checkNotNull(e.audioReceipt)
                    currentId=id
                    val haptic=window.decorView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    check(lab.gestureConfirmationBusy)
                    lab.confirmGesture(receipt) // replay during playback
                    val o=awaitPlayback(lab,before,id)
                    lab.confirmGesture(receipt) // replay after playback
                    delay(100)
                    check(lab.lastSpellPlayback?.count==before+1&&!lab.gestureConfirmationBusy)
                    val request=o.startReturnedAt-checkNotNull(o.issuedAt)
                    val advance=checkNotNull(o.firstMediaProgressAt)-checkNotNull(o.issuedAt)
                    check(request>=0&&advance>=request)
                    timings+=request;progress+=advance
                    lines+="GESTO "+id+" OK retorno_ms="+request+" avanco_ms="+advance+" haptic_api="+haptic
                    publish()
                }
                lines+="GESTOS_INTEGRADOS=62/62; retorno_"+stats(timings)+"; avanco_"+stats(progress)
                testSuccessive(lab)
                testRejected(lab)
                currentId=null
                val texts=NarrationContent.texts().values.associateBy(NarrationContent::key)
                check(texts.size==275)
                for((i,entry) in texts.entries.withIndex()){
                    requireOffline();status="Narração "+(i+1)+"/275"
                    playNarration(lab,entry.value)
                    lines+="NARRACAO "+entry.key+" OK";publish()
                }
                lines+="NARRACOES_DIGITAIS=275/275"
                reviewKeys=directory.resolve("review.txt").readLines()
                check(reviewKeys.size==86)
                reviewAvailable=true
                lines+="REVISAO_AUDITIVA_86=PENDENTE; VIBRACAO_FISICA=PENDENTE; LATENCIA_ACUSTICA=PENDENTE; UI_PRODUCAO=PENDENTE; CERTIFICADO=NAO"
                status="Campanha digital concluída. Faça a revisão auditiva opcional ou copie o relatório."
            }catch(e:CancellationException){
                lines+="INTERROMPIDO";status="Teste interrompido.";throw e
            }catch(e:Exception){
                lines+="FALHA: "+(e.message?:e.javaClass.simpleName);status="Teste não concluído. Copie o relatório."
            }finally{player?.stop();currentId=null;busy=false;publish()}
        }
    }

    private fun makeEvent(id:String):LocalTrainingSpellEvent{
        val record=checkNotNull(CanonicalSpell62.find(id))
        val original=authority.securityContext();val now=SystemClock.elapsedRealtime()
        val attempt=checkNotNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-5000,.85))
        record.steps.forEachIndexed{index,gesture->
            val end=now-(record.steps.lastIndex-index)*1000L
            check(attempt.trace(TrajectoryRecognizer.fixture(gesture,profile,end),end))
        }
        val completedAt=SystemClock.elapsedRealtime()
        val event=checkNotNull(attempt.finishLocalEvent(completedAt))
        val consumer=LocalTrainingSpellConsumer(attempt.localEventSessionId,profile,CatalogueGuides.entries.keys,original,authority)
        check(consumer.consume(event,completedAt)==id)
        check(consumer.consume(event,completedAt)==null)
        return event
    }

    // Mirrors the production panels' busy check before final admission. The
    // wrapper is not proof of the actual production touchscreen/physical UI.
    private fun admit(lab:LocalSpeechLab,id:String):LocalTrainingSpellEvent?{
        if(lab.gestureConfirmationBusy)return null
        val event=makeEvent(id)
        lab.confirmGesture(checkNotNull(event.audioReceipt))
        return event
    }

    private suspend fun awaitPlayback(lab:LocalSpeechLab,before:Long,id:String):SpellPlaybackObservation{
        val deadline=SystemClock.elapsedRealtime()+12000
        while(SystemClock.elapsedRealtime()<deadline){
            requireOffline()
            val o=lab.lastSpellPlayback
            if(o!=null&&o.count>before&&o.completed){
                check(o.count==before+1&&o.spellId==id)
                return o
            }
            delay(10)
        }
        error("Sem conclusão de áudio: "+id+" / "+lab.status)
    }
    private suspend fun testSuccessive(lab:LocalSpeechLab){
        val before=lab.lastSpellPlayback?.count?:0L
        checkNotNull(admit(lab,"arania_exumai"))
        check(lab.gestureConfirmationBusy)
        check(admit(lab,"nox")==null) // before acceptance, not discarded accepted event
        awaitPlayback(lab,before,"arania_exumai")
        check(!lab.gestureConfirmationBusy)
        checkNotNull(admit(lab,"nox"))
        awaitPlayback(lab,before+1,"nox")
        lines+="ESPERA_WRAPPER=OK; PRIMEIRA_INTEGRAL=OK; SEGUNDA_APOS_CONCLUSAO=OK; UI_PRODUCAO_NAO_MEDIDA"
        publish()
    }
    private suspend fun testRejected(lab:LocalSpeechLab){
        val before=lab.lastSpellPlayback?.count?:0L
        val original=authority.securityContext()
        val now=SystemClock.elapsedRealtime()
        val rejected=checkNotNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-1000,.85))
        check(!rejected.trace(TrajectoryRecognizer.fixture(LabGesture.UP,profile,now,false),now))
        check(rejected.finishLocalEvent(now)==null)
        val cancelled=checkNotNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-1000,.85))
        cancelled.cancel();check(cancelled.finishLocalEvent(now)==null)
        val revoked=checkNotNull(makeEvent("lumos").audioReceipt)
        authority.revokeAll()
        lab.confirmGesture(revoked)
        lab.applyPreferences(LocalPreferences(sound=false))
        lab.confirmGesture(checkNotNull(makeEvent("lumos").audioReceipt))
        delay(1200)
        check((lab.lastSpellPlayback?.count?:0L)==before)
        lab.applyPreferences(LocalPreferences(sound=true))
        lines+="NEGATIVO_CANCELADO_REVOGADO_SOM_DESATIVADO=OK; TETO_PIN_DURANTE_REPRODUCAO=PENDENTE"
        publish()
    }
    private suspend fun playNarration(lab:LocalSpeechLab,text:String){
        lab.speakText(text)
        val deadline=SystemClock.elapsedRealtime()+95000
        var started=false
        while(SystemClock.elapsedRealtime()<deadline){
            requireOffline()
            if(lab.status.startsWith("Narração pré-gerada offline"))started=true
            if(!lab.speaking){
                check(started&&lab.status=="Narração encerrada"){"Narração não concluída: "+lab.status}
                return
            }
            delay(15)
        }
        error("Tempo de narração excedido")
    }
    private fun listenReview(){
        if(busy||reviewIndex>=reviewKeys.size)return
        val lab=player?:return
        busy=true;reviewCanAnswer=false
        val key=reviewKeys[reviewIndex]
        reviewText=NarrationContent.texts().values.first{NarrationContent.key(it)==key}
        task=lifecycleScope.launch{
            try{requireOffline();playNarration(lab,reviewText);reviewCanAnswer=true}
            catch(e:CancellationException){throw e}
            catch(e:Exception){status="Revisão não concluída: "+e.message}
            finally{lab.stop();busy=false}
        }
    }
    private fun recordReview(verdict:String){
        if(!reviewCanAnswer||reviewIndex>=reviewKeys.size)return
        val key=reviewKeys[reviewIndex]
        if(resumeMode&&!resumePrefs.edit().putString("review_"+key,verdict).commit()){
            status="Falha ao salvar revisão. Tente novamente.";return
        }
        reviewIndex++
        reviews[key]=verdict;lines+="REVISAO "+key+" "+verdict
        reviewCanAnswer=false;reviewText="";publish()
    }
    private fun stats(values:List<Long>):String{
        val sorted=values.sorted();val n=sorted.size
        val median=if(n%2==0)(sorted[n/2-1]+sorted[n/2])/2.0 else sorted[n/2].toDouble()
        return "mediana_ms="+median+" P95_ms="+sorted[kotlin.math.ceil(n*.95).toInt()-1]
    }
    private fun publish(){report=lines.joinToString("\n")}
}
