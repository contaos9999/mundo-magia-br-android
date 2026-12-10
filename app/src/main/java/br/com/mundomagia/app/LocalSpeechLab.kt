package br.com.mundomagia.app

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import br.com.mundomagia.domain.*

/** Local playback only. This component has no recognition input or spell callback. */
class LocalSpeechLab(private val context:Context,private val authority:ProtectedSessionAuthority) {
    private val main=Handler(Looper.getMainLooper())
    private val parentAudio=ParentPinVault(context)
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
    private fun live(token:Long)=!closed&&token==generation&&authority.decisionForLocalContext(sessionContext)==PolicyDecision.LOCAL_ONLY
    private val lifecycleOwner=context as? LifecycleOwner
    private val lifecycleObserver=LifecycleEventObserver{_,event->
        if(event==Lifecycle.Event.ON_PAUSE&&speaking){stop();status="Narração encerrada ao sair do primeiro plano"}
    }
    init{lifecycleOwner?.lifecycle?.addObserver(lifecycleObserver)}
    var speaking by mutableStateOf(false);private set
    private var fallbackUnavailable by mutableStateOf(false)
    private var soundAllowed by mutableStateOf(false)
    val ttsReady get()=soundAllowed&&(prerecorded.isNotEmpty()||!fallbackUnavailable)
    var status by mutableStateOf("Narração disponível conforme as preferências");private set
    fun applyPreferences(value:LocalPreferences?){
        soundAllowed=value?.sound==true
        if(!soundAllowed&&speaking){stop();status="Narração desativada. Consulte o texto."}
    }
    private fun cancelTimer(){timer?.let(main::removeCallbacks);timer=null}
    private val guard=object:Runnable{
        override fun run(){
            if(!speaking)return
            if(!live(generation)){stop();status="Contexto de áudio revogado";return}
            main.postDelayed(this,50)
        }
    }
    fun stop(){
        generation++;sessionContext=null;cancelTimer();main.removeCallbacks(guard)
        speaking=false
        val oldEngine=tts;tts=null
        try{oldEngine?.stop()}catch(_:Exception){};try{oldEngine?.shutdown()}catch(_:Exception){}
        val oldPlayer=player;player=null
        runCatching{oldPlayer?.release()}
    }
    fun close(){closed=true;lifecycleOwner?.lifecycle?.removeObserver(lifecycleObserver);stop()}
    internal fun acquisitionIdle()=tts==null&&player==null&&timer==null&&!speaking&&sessionContext==null
    private fun deadline(token:Long,ms:Long){
        cancelTimer();val task=Runnable{if(token==generation){stop();status="Tempo de sessão encerrado"}}
        timer=task;main.postDelayed(task,ms);main.removeCallbacks(guard);main.post(guard)
    }
    fun speak(spell:SpellEntry)=speakPromptAuthorized(NarrationContent.spellPrompt(spell),authority.securityContext())
    fun speakGuide(spell:SpellEntry)=speakPromptAuthorized(NarrationContent.guidePrompt(spell),authority.securityContext())
    internal fun speakPromptAuthorized(prompt:SpeechPrompt?,security:SecurityContext?){
        val text=prompt?.acceptedText()
        if(text==null){status="Conteúdo de narração indisponível ou incompatível.";return}
        speakAuthorized(text,security)
    }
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
