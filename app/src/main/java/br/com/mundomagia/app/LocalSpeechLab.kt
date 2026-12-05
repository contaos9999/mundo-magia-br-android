package br.com.mundomagia.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import br.com.mundomagia.domain.*
import java.util.Locale

/** Explicit one-shot training, on-device provider only, never dispatches effects. */
class LocalSpeechLab(private val context:Context,private val authority:ProtectedSessionAuthority) {
    private val main=Handler(Looper.getMainLooper())
    private val parentAudio=ParentPinVault(context)
    private var recognizer:SpeechRecognizer?=null
    private var tts:TextToSpeech?=null
    private var player:MediaPlayer?=null
    private val prerecorded=runCatching{
        context.assets.open("narration/inventory.txt").bufferedReader().use{reader->
            val rows=reader.readLines()
            require(rows.size in 200..255&&rows.distinct().size==rows.size&&rows.all{it.matches(Regex("[0-9a-f]{64}"))})
            rows.toSet()
        }
    }.getOrDefault(emptySet())
    private var generation=0L
    private var timer:Runnable?=null
    private var closed=false
    private var sessionContext:SecurityContext?=null
    private var recognitionWatch:AutoCloseable?=null
    private fun live(token:Long)=!closed&&token==generation&&authority.decisionForLocalContext(sessionContext)==PolicyDecision.LOCAL_ONLY
    private fun microphoneAllowed()=context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
    private val lifecycleOwner=context as? LifecycleOwner
    private fun foreground()=lifecycleOwner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED)==true
    private fun recognitionLive(token:Long)=live(token)&&listening&&!speaking&&microphoneAllowed()&&foreground()
    private val lifecycleObserver=LifecycleEventObserver{_,event->
        if(event==Lifecycle.Event.ON_PAUSE&&listening){stop();status="Sessão de voz encerrada ao sair do primeiro plano"}
    }
    init{lifecycleOwner?.lifecycle?.addObserver(lifecycleObserver)}
    var listening by mutableStateOf(false);private set
    var speaking by mutableStateOf(false);private set
    private var fallbackUnavailable by mutableStateOf(false)
    private var soundAllowed by mutableStateOf(false)
    val ttsReady get()=soundAllowed&&(prerecorded.isNotEmpty()||!fallbackUnavailable)
    var status by mutableStateOf("Voz local: nenhuma sessão iniciada");private set
    var recognized by mutableStateOf<String?>(null);private set
    fun applyPreferences(value:LocalPreferences?){
        soundAllowed=value?.sound==true
        if(!soundAllowed&&speaking){stop();status="Narração desativada. Consulte o texto."}
    }
    private fun cancelTimer(){timer?.let(main::removeCallbacks);timer=null}
    private val guard=object:Runnable{
        override fun run(){
            if(!listening&&!speaking)return
            if(!live(generation)){stop();status="Contexto de áudio revogado";return}
            if(listening&&!microphoneAllowed()){stop();status="Permissão de microfone revogada";return}
            if(listening&&!foreground()){stop();status="Sessão de voz encerrada ao sair do primeiro plano";return}
            main.postDelayed(this,50)
        }
    }
    fun stop(){
        generation++;sessionContext=null;cancelTimer();main.removeCallbacks(guard)
        recognitionWatch?.close();recognitionWatch=null
        val old=recognizer;recognizer=null
        listening=false;speaking=false;recognized=null
        try{old?.cancel()}catch(_:Exception){};try{old?.destroy()}catch(_:Exception){}
        val oldEngine=tts;tts=null
        try{oldEngine?.stop()}catch(_:Exception){};try{oldEngine?.shutdown()}catch(_:Exception){}
        val oldPlayer=player;player=null
        runCatching{oldPlayer?.release()}
    }
    fun close(){closed=true;lifecycleOwner?.lifecycle?.removeObserver(lifecycleObserver);stop()}
    private fun deadline(token:Long,ms:Long){
        cancelTimer();val task=Runnable{if(token==generation){stop();status="Tempo de sessão encerrado"}}
        timer=task;main.postDelayed(task,ms);main.removeCallbacks(guard);main.post(guard)
    }
    fun listen(onRecognized:((SpellEntry,Float)->Unit)?=null)=listenAuthorized(authority.securityContext(),onRecognized)
    internal fun listenAuthorized(security:SecurityContext?,onRecognized:((SpellEntry,Float)->Unit)?=null)=listenMatched(
        {text,confidence->ClosedVocabulary.match(text,confidence)}, {it.name}, onRecognized,security=security)
    fun listenWithThreshold(minConfidence:Double,onRecognized:((SpellEntry,Float)->Unit)?=null)=
        listenWithThresholdAuthorized(minConfidence,authority.securityContext(),onRecognized)
    internal fun listenWithThresholdAuthorized(minConfidence:Double,security:SecurityContext?,onRecognized:((SpellEntry,Float)->Unit)?=null){
        require(minConfidence in .85..1.0)
        listenMatched({text,score->if(score!=null&&score.toDouble()>=minConfidence)ClosedVocabulary.match(text,score)else null},{it.name},onRecognized,security=security)
    }
    fun listenPersonal(enabled:Boolean,profile:String,spells:List<PersonalSpell>?,onRecognized:(PersonalSpell,Float)->Unit){
        val security=authority.securityContext()
        val catalogue = PersonalCatalogue.compose(enabled, profile, "", spells)
        if (!enabled || !catalogue.available || catalogue.entries.isEmpty() || security.profileId!=profile || authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY) return
        listenMatched(
            { text, confidence -> PersonalModelPort.voice(enabled, profile, catalogue.entries, text, confidence) },
            { it.name },
            onRecognized,
            catalogue.entries.map { it.name },
            security=security,
        )
    }

    private fun <T> listenMatched(
        match: (String, Float?) -> T?, name: (T) -> String,
        onRecognized: ((T, Float) -> Unit)?, biasPhrases: List<String> = emptyList(),
        security:SecurityContext?=authority.securityContext(),
    ) {
        if(closed||speaking||listening)return
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){status="Contexto de voz indisponível";return}
        stop()
        if(!microphoneAllowed()){status="Permissão de microfone necessária";return}
        if(!foreground()){status="Reconhecimento exige tela em primeiro plano";return}
        if(!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)){status="Reconhecimento local indisponível. Use o treino de gestos.";return}
        sessionContext=security
        val token=generation
        recognitionWatch=authority.watchLocalRevocation(security) {
            val cancel=Runnable {
                if(token==generation){
                    stop()
                    status="Contexto de voz revogado"
                }
            }
            if(Looper.myLooper()==main.looper)cancel.run() else main.postAtFrontOfQueue(cancel)
        }
        if(recognitionWatch==null||!live(token)){stop();status="Contexto de voz indisponível";return}
        try{
            val r=SpeechRecognizer.createOnDeviceSpeechRecognizer(context);recognizer=r
            r.setRecognitionListener(object:RecognitionListener{
                override fun onReadyForSpeech(params:Bundle?){if(recognitionLive(token))status="Fale apenas o nome de um feitiço"}
                override fun onBeginningOfSpeech(){}
                override fun onRmsChanged(rmsdB:Float){}
                override fun onBufferReceived(buffer:ByteArray?){buffer?.fill(0)}
                override fun onEndOfSpeech(){if(recognitionLive(token))status="Analisando localmente"}
                override fun onError(error:Int){if(token==generation){val authorized=recognitionLive(token);stop();status=if(authorized)"Reconhecimento local indisponível ou não reconhecido (código $error)." else "Contexto de voz revogado"}}
                override fun onResults(results:Bundle?){
                    if(token!=generation||!listening||speaking)return
                    if(!recognitionLive(token)){stop();status="Contexto de voz revogado";return}
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES) ?: floatArrayOf()
                    val hypothesis = ClosedVocabulary.firstUnambiguous(words, scores)
                    val result = hypothesis?.let { (text, score) -> match(text, score) }
                    val completedContext=sessionContext
                    stop()
                    if(!microphoneAllowed()||!foreground()||authority.decisionForLocalContext(completedContext)!=PolicyDecision.LOCAL_ONLY)return
                    recognized = result?.let(name)
                    status = result?.let { "Reconhecido: " + name(it) } ?: "Nome desconhecido, ambíguo ou confiança insuficiente."
                    if (result != null && hypothesis != null) onRecognized?.invoke(result, hypothesis.second)
                }
                override fun onPartialResults(partialResults:Bundle?){}
                override fun onEvent(eventType:Int,params:Bundle?){}
            })
            listening=true;status="Iniciando reconhecimento local"
            val intent=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE,"pt-BR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false)
                if (Build.VERSION.SDK_INT >= 33 && biasPhrases.isNotEmpty()) {
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(biasPhrases))
                }
            }
            if(!recognitionLive(token)){stop();status="Contexto de voz revogado";return}
            if(Build.VERSION.SDK_INT>=33){
                status="Verificando modelo PT-BR instalado"
                deadline(token,5000)
                r.checkRecognitionSupport(intent,context.mainExecutor,object:android.speech.RecognitionSupportCallback{
                    private var answered=false
                    override fun onSupportResult(support:android.speech.RecognitionSupport){
                        if(answered)return
                        answered=true
                        if(!recognitionLive(token)||recognizer!==r)return
                        val readiness=VoiceModelReadiness.classify(support.installedOnDeviceLanguages,
                            support.pendingOnDeviceLanguages,support.supportedOnDeviceLanguages)
                        if(readiness!=VoiceModelState.INSTALLED){
                            stop()
                            status=when(readiness){
                                VoiceModelState.PENDING->"Modelo PT-BR aguardando instalação; use gestos."
                                VoiceModelState.AVAILABLE->"Modelo PT-BR não instalado; use gestos."
                                else->"Modelo PT-BR local não confirmado; use gestos."
                            }
                            return
                        }
                        try{
                            status="Iniciando reconhecimento local"
                            r.startListening(intent);deadline(token,10000)
                        }catch(_:Exception){stop();status="Falha ao iniciar voz local"}
                    }
                    override fun onError(error:Int){
                        if(answered)return
                        answered=true
                        if(recognitionLive(token)&&recognizer===r){
                            stop();status="Não foi possível confirmar modelo PT-BR local (código $error)."
                        }
                    }
                })
            }else{
                // API 31/32 have no model inventory API; retain the explicit
                // on-device provider and fail on its error, never use cloud.
                r.startListening(intent);deadline(token,10000)
            }
        }catch(_:Exception){stop();status="Falha ao iniciar voz local; nenhum serviço de nuvem utilizado pelo app"}
    }
    fun speak(spell:SpellEntry)=speakText(NarrationContent.spell(spell))
    private fun playRecorded(text:String,token:Long,gain:Float):Boolean{
        val key=NarrationContent.key(text)
        if(key !in prerecorded)return false
        return try{
            val audio=MediaPlayer();player=audio
            audio.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            audio.setVolume(gain,gain)
            context.assets.openFd("narration/"+key+".ogg").use{fd->audio.setDataSource(fd.fileDescriptor,fd.startOffset,fd.length)}
            audio.setOnPreparedListener{
                if(player===audio&&live(token)&&soundAllowed){
                    val currentGain=minOf(gain,AudioSafetyPolicy.gain(parentAudio.audioCeiling()))
                    if(currentGain<=0f){stop();status="Áudio bloqueado pelo limite do responsável.";return@setOnPreparedListener}
                    audio.setVolume(currentGain,currentGain)
                    val duration=audio.duration
                    if(duration !in 100..90000){stop();status="Áudio local inválido";return@setOnPreparedListener}
                    try{audio.start();status="Narração pré-gerada offline; pronúncia sintética não revisada";deadline(token,duration.toLong()+2000)}
                    catch(_:Exception){stop();status="Falha na reprodução offline"}
                }else if(player===audio&&token==generation){stop();status="Contexto de áudio revogado"}
            }
            audio.setOnCompletionListener{if(player===audio&&token==generation){val authorized=live(token);stop();status=if(authorized)"Narração encerrada" else "Contexto de áudio revogado"}}
            audio.setOnErrorListener{_,_,_->if(player===audio&&token==generation){stop();status="Falha na reprodução offline"};true}
            speaking=true;status="Preparando áudio offline";audio.prepareAsync();deadline(token,5000);true
        }catch(_:Exception){val failed=player;player=null;runCatching{failed?.release()};speaking=false;false}
    }
    fun speakText(text:String)=speakAuthorized(text,authority.securityContext())
    internal fun speakAuthorized(text:String,security:SecurityContext?){
        if(text.length !in 1..500)return
        if(closed)return
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){status="Contexto de áudio indisponível";return}
        stop()
        if(!soundAllowed){status="Narração desativada. Consulte o texto.";return}
        val gain=AudioSafetyPolicy.gain(parentAudio.audioCeiling())
        if(gain<=0f){status="Áudio bloqueado pelo limite do responsável.";return}
        sessionContext=security
        val token=generation
        if(!live(token)){stop();status="Contexto de áudio indisponível";return}
        if(playRecorded(text,token,gain))return
        if(fallbackUnavailable){stop();status="Voz PT-BR local indisponível. Consulte o texto.";return}
        // No external TTS service is initialized at app startup. Only an explicit,
        // live speech request may initialize it; prerecorded clips need no provider.
        try{
            speaking=true;status="Preparando voz PT-BR local";deadline(token,5000)
            tts=TextToSpeech(context.applicationContext){code->main.post{
                if(!live(token))return@post
                val engine=tts
                try{
                    val local=engine?.voices?.filter{it.locale.language=="pt"&&it.locale.country=="BR"&&!it.isNetworkConnectionRequired&&"notInstalled" !in it.features}
                        ?.sortedByDescending{it.quality}?.firstOrNull()
                    if(code!=TextToSpeech.SUCCESS||engine==null||local==null||engine.setVoice(local)!=TextToSpeech.SUCCESS){
                        fallbackUnavailable=true;stop();status="Voz PT-BR local indisponível. Consulte o texto."
                    }else if(live(token))speakLocalEngine(engine,text,token,gain)
                }catch(_:Exception){fallbackUnavailable=true;stop();status="Voz local indisponível. Consulte o texto."}
            }}
        }catch(_:Exception){fallbackUnavailable=true;stop();status="Falha ao preparar voz local"}
    }
    private fun speakLocalEngine(engine:TextToSpeech,text:String,token:Long,gain:Float){
        val utterance="training-"+token
        try{
            engine.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
                override fun onStart(id:String?){}
                override fun onDone(id:String?){main.post{if(token==generation&&id==utterance){val authorized=live(token)&&soundAllowed;stop();status=if(authorized)"Narração encerrada" else "Contexto de áudio revogado"}}}
                @Deprecated("Android callback") override fun onError(id:String?){main.post{if(token==generation&&id==utterance){stop();status="Narração local indisponível"}}}
            })
            speaking=true;status="Narração sintética local; pronúncia não revisada"
            val currentGain=minOf(gain,AudioSafetyPolicy.gain(parentAudio.audioCeiling()))
            if(currentGain<=0f){stop();status="Áudio bloqueado pelo limite do responsável.";return}
            val params=Bundle().apply{putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,currentGain)}
            if(!live(token)){stop();status="Contexto de áudio revogado";return}
            if(engine.speak(text,TextToSpeech.QUEUE_FLUSH,params,utterance)!=TextToSpeech.SUCCESS){stop();status="Narração local indisponível"}else deadline(token,20000)
        }catch(_:Exception){stop();status="Falha na narração local"}
    }
}
