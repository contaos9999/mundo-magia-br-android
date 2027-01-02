package br.com.mundomagia.app

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.AudioManager
import android.media.AudioFocusRequest
import android.os.SystemClock
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import br.com.mundomagia.domain.*

/** In-memory observation of MediaPlayer start request and completion, not acoustic onset.
 * Does not grant authorization, contain a profile, or leave private process memory. */
internal data class SpellPlaybackObservation(
    val count:Long,val spellId:String,val issuedAt:Long?,val startRequestedAt:Long,
    val completed:Boolean=false,val startReturnedAt:Long=startRequestedAt,val firstMediaProgressAt:Long?=null
)

/** Presentation-only state emitted after an accepted canonical gesture. Not a gesture receipt or grant. */
internal class SpellAvStartGate(private var audioExpected:Boolean) {
    private var audio:(()->Unit)?=null
    private var video:(()->Unit)?=null
    private var videoAbsent=false
    private var closed=false
    fun audioReady(start:()->Unit){if(!closed){audio=start;flush()}}
    fun videoReady(start:()->Unit){if(!closed&&!videoAbsent){video=start;flush()}}
    fun withoutVideo(){videoAbsent=true;video=null;flush()}
    /** The film is late: the voice starts now and the film comes in by itself as soon as it is ready. */
    fun audioFirst(){val a=audio;audioExpected=false;audio=null;if(!closed)a?.invoke();flush()}
    fun withoutAudio(){audioExpected=false;audio=null;flush()}
    fun cancel(){closed=true;audio=null;video=null}
    private fun flush(){
        if(closed||(!videoAbsent&&video==null)||(audioExpected&&audio==null))return
        val v=video;val a=audio;cancel();v?.invoke();a?.invoke()
    }
}
internal data class OptionalSpellVisualCue(
    val spellId: String, val security: SecurityContext, val serial: Long, val avGate: SpellAvStartGate? = null, val stillLive: () -> Boolean
)

/** Local playback only. This component has no recognition input or protected-effect callback. */
class LocalSpeechLab(private val context:Context,private val authority:ProtectedSessionAuthority,private val visualHostAvailable:Boolean=false) {
    private val main=Handler(Looper.getMainLooper())
    private val parentAudio=AudioLimit(context)
    private var tts:TextToSpeech?=null
    private var player:MediaPlayer?=null
    private val spellLibrary=PrivateSpellAudioLibrary(context)
    private val masteredAudio=V3kPrivateAudio(context)
    private val spellEvents=SpellAudioEventGate()
    private val audioManager=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var spellFocus:AudioFocusRequest?=null
    private var spellGuard:(()->Boolean)?=null
    private val spellIo=Executors.newSingleThreadExecutor()
    private val libraryIo=Executors.newSingleThreadExecutor()
    private var pendingLookup:Future<*>?=null
    private var spellGain:Float?=null
    private data class PendingConfirmation(val record:CanonicalSpellRecord,val context:SecurityContext,
        val issuedAt:Long,val stillLive:(()->Boolean)?)
    private val confirmations=SpellAudioSerialQueue<PendingConfirmation>(presentationAgeMs=15_000L)
    private var visualTimeout:Runnable?=null
    private var confirmationContext:SecurityContext?=null
    private var activeConfirmation by mutableStateOf(false)
    private var visualSerial=0L
    internal var optionalVisualCue by mutableStateOf<OptionalSpellVisualCue?>(null); private set
    internal var supplementalPreviewActive by mutableStateOf(false); private set
    internal fun dismissOptionalVisual(serial: Long) {
        if (optionalVisualCue?.serial != serial) return
        val gate=optionalVisualCue?.avGate
        clearVisual(cancelGate=false)
        gate?.withoutVideo()
        advanceConfirmation()
    }
    internal val gestureConfirmationBusy: Boolean get() = activeConfirmation || optionalVisualCue != null
    private fun clearVisual(cancelGate:Boolean=true){if(cancelGate)optionalVisualCue?.avGate?.cancel();visualTimeout?.let(main::removeCallbacks);visualTimeout=null;optionalVisualCue=null}
    private var observationGeneration:Long?=null
    private val confirmationNoticeNotice=NoticeState("")
    var confirmationNotice by confirmationNoticeNotice;private set
    private val queueExpiry=Runnable{expireConfirmations()}
    private fun expireConfirmations(){
        main.removeCallbacks(queueExpiry)
        val n=confirmations.expire(SystemClock.elapsedRealtime())
        if(n>0){expiredConfirmationCount+=n;confirmationNotice="O som do feitiço demorou e não tocou. O seu gesto valeu."}
        confirmations.nextExpiration()?.let{at->main.postDelayed(queueExpiry,
            (at-SystemClock.elapsedRealtime()).coerceAtLeast(1))}
    }
    private fun finishConfirmation(message:String){
        if(!activeConfirmation){stop();status=message;return}
        if(!live(generation)){stop();status=message;return}
        val gate=optionalVisualCue?.avGate
        resetPlayback(preserveVisual=true);status=message
        gate?.withoutAudio()
        advanceConfirmation()
    }
    /** Neither channel can advance past the other; a video can complete even when sound is disabled or unavailable. */
    private fun advanceConfirmation(){
        if(gestureConfirmationBusy)return
        if(lifecycleOwner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED)==false){stop();return}
        confirmationContext=null
        expireConfirmations()
        while(true){
            val next=confirmations.poll(SystemClock.elapsedRealtime())?:break
            if(authority.decisionForLocalContext(next.context)!=PolicyDecision.LOCAL_ONLY||
                next.stillLive?.invoke()==false)continue
            startConfirmation(next)
            if(gestureConfirmationBusy)return
        }
        main.removeCallbacks(queueExpiry)
    }
    private fun startConfirmation(next:PendingConfirmation){
        if(closed||authority.decisionForLocalContext(next.context)!=PolicyDecision.LOCAL_ONLY||next.stillLive?.invoke()==false)return
        confirmationContext=next.context
        // V3U: audio-only consumers must not wait for an absent visual host.
        if(visualHostAvailable)publishSpellVisual(next.record,next.context,next.stillLive)
        if(spellAllowed&&AudioSafetyPolicy.gain(parentAudio.percent())>0f)
            playSpell(next.record,next.context,next.issuedAt,next.stillLive)
    }
    internal var lastSpellPlayback:SpellPlaybackObservation?=null;private set
    internal var completedConfirmationCount=0L;private set
    internal var expiredConfirmationCount=0L;private set
    internal val statusRevision get()=statusNotice.revision
    internal val confirmationRevision get()=confirmationNoticeNotice.revision
    val spellAudioEnabled get()=spellAllowed
    suspend fun importSpellLibrary(uri:Uri):Boolean {
        stop()
        status="Verificando biblioteca privada."
        return try{
            val accepted=withContext(Dispatchers.IO){
                context.contentResolver.openInputStream(uri)?.use{spellLibrary.install(it)}==true
            }
            status=if(accepted)"Biblioteca individual disponível offline." else "Biblioteca não importada."
            accepted
        }catch(e:CancellationException){throw e}catch(_:Exception){
            status="Arquivo incompatível ou corrompido. Biblioteca anterior preservada.";false
        }
    }
    private val prerecorded=runCatching{
        context.assets.open("narration/inventory.txt").bufferedReader().use{reader->
            val rows=reader.readLines()
            require(rows.size in 200..275&&rows.distinct().size==rows.size&&rows.all{it.matches(Regex("[0-9a-f]{64}"))})
            rows.toSet()
        }
    }.getOrDefault(emptySet())
    private var generation=0L
    private var timer:Runnable?=null
    private var closed=false
    private var sessionContext:SecurityContext?=null
    private fun live(token:Long)=!closed&&token==generation&&authority.decisionForLocalContext(sessionContext)==PolicyDecision.LOCAL_ONLY&&spellGuard?.invoke()!=false
    private val lifecycleOwner=context as? LifecycleOwner
    private val lifecycleObserver=LifecycleEventObserver{_,event->
        if(event==Lifecycle.Event.ON_PAUSE){
            if(speaking||gestureConfirmationBusy){stop();status="Apresentação encerrada ao sair do primeiro plano"}
        }
    }
    init{
        lifecycleOwner?.lifecycle?.addObserver(lifecycleObserver)
        if(BuildConfig.PRIVATE_SPELL_AUDIO_BUNDLED){
            libraryIo.execute{runCatching{spellLibrary.installBundled()}}
        }
    }
    var speaking by mutableStateOf(false);private set
    private var fallbackUnavailable by mutableStateOf(false)
    private var spellAllowed by mutableStateOf(false)
    private var narrationAllowed by mutableStateOf(false)
    /** Free text needs the device voice; false once it proved missing. */
    val canSpeakText get()=narrationAllowed&&!fallbackUnavailable
    private var narrationFinished:(()->Unit)?=null
    /** No sound may play now. */
    val silent get()=!spellAllowed&&!narrationAllowed
    val ttsReady get()=narrationAllowed&&(prerecorded.isNotEmpty()||!fallbackUnavailable)
    private val statusNotice=NoticeState("Narração disponível conforme as preferências")
    var status by statusNotice;private set
    fun applyPreferences(value:LocalPreferences?){
        val nextSpell=value?.let{it.sound&&it.spellSound}==true
        val nextNarration=value?.let{it.sound&&it.narrationSound}==true
        val changed=spellAllowed!=nextSpell||narrationAllowed!=nextNarration
        spellAllowed=nextSpell;narrationAllowed=nextNarration
        // Revocation or a toggle cancels pending playback/confirmations; no channel can bypass the master gate.
        // Silence is a state shown on the page ([silent]), never an event: a profile being loaded silences
        // the sound for an instant, and an event would open a false window later.
        if(changed){stop();status=""}
    }
    private fun cancelTimer(){timer?.let(main::removeCallbacks);timer=null}
    private val guard=object:Runnable{
        override fun run(){
            if(!speaking)return
            if(!live(generation)){stop();status="O som parou.";return}
            spellGain?.let{initial->
                val current=minOf(initial,AudioSafetyPolicy.gain(parentAudio.percent()))
                if(!spellAllowed||current<=0f){finishConfirmation("O som está desligado.");return}
                runCatching{player?.setVolume(current,current)}
            }
            val observation=lastSpellPlayback
            if(activeConfirmation&&observationGeneration==generation&&observation!=null&&!observation.completed&&observation.firstMediaProgressAt==null&&
                runCatching{player?.isPlaying==true&&(player?.currentPosition?:0)>0}.getOrDefault(false)){
                val progressAt=SystemClock.elapsedRealtime()
                lastSpellPlayback=observation.copy(firstMediaProgressAt=progressAt)
                optionalVisualCue?.let{cue->android.util.Log.i("MMBR_AV", "serial=${cue.serial} audio_progress_ms=$progressAt")}
            }
            val awaitingProgress=activeConfirmation&&observationGeneration==generation&&lastSpellPlayback?.firstMediaProgressAt==null
            main.postDelayed(this,if(awaitingProgress)10L else 50L)
        }
    }
    fun stop(){
        val dropped=confirmations.clear();main.removeCallbacks(queueExpiry)
        if(dropped>0)confirmationNotice="Confirmações pendentes canceladas pelo encerramento da sessão."
        confirmationContext=null
        resetPlayback()
    }
    private fun resetPlayback(preserveVisual:Boolean=false){
        if(!preserveVisual)clearVisual()
        supplementalPreviewActive=false;narrationFinished=null
        activeConfirmation=false;observationGeneration=null
        generation++;sessionContext=null;spellGuard=null;spellGain=null;cancelTimer();main.removeCallbacks(guard)
        pendingLookup?.cancel(true);pendingLookup=null
        val oldFocus=spellFocus;spellFocus=null;runCatching{oldFocus?.let(audioManager::abandonAudioFocusRequest)}
        speaking=false
        val oldEngine=tts;tts=null
        try{oldEngine?.stop()}catch(_:Exception){};try{oldEngine?.shutdown()}catch(_:Exception){}
        val oldPlayer=player;player=null
        runCatching{oldPlayer?.release()}
    }
    fun close(){closed=true;lifecycleOwner?.lifecycle?.removeObserver(lifecycleObserver);stop();spellIo.shutdownNow();libraryIo.shutdownNow()}
    internal fun acquisitionIdle()=tts==null&&player==null&&timer==null&&pendingLookup==null&&spellFocus==null&&!speaking&&sessionContext==null&&confirmations.size==0&&optionalVisualCue==null
    /** A decorative sound that runs late just stops; only what the person asked to hear reports the timeout. */
    private fun deadline(token:Long,ms:Long,quiet:Boolean=false){
        cancelTimer();val task=Runnable{if(token==generation){if(activeConfirmation&&live(token))finishConfirmation("Tempo de confirmação encerrado") else {stop();if(!quiet)status="O som parou."}}}
        timer=task;main.postDelayed(task,ms);main.removeCallbacks(guard);main.post(guard)
    }
    /** Explicit teaching playback is separate from success-event playback. */
    fun speakSpellReference(spell:SpellEntry){
        val record=CanonicalSpell62.find(spell.id)?.takeIf{it.spell==spell}?:return
        if(gestureConfirmationBusy){confirmationNotice="Espere o som acabar.";return}
        playSpell(record,authority.securityContext(),null,null)
    }
    /** Only existing successful gesture consumers call this method, never narration or manual choice. */
    internal fun confirmGesture(receipt:GestureAudioReceipt,stillLive:(()->Boolean)?=null){
        if(stillLive?.invoke()==false||closed)return
        val now=SystemClock.elapsedRealtime()
        val record=spellEvents.accept(receipt,authority,now)?:return
        val pending=PendingConfirmation(record,receipt.context,receipt.issuedAt,stillLive)
        if(gestureConfirmationBusy&&confirmationContext==receipt.context){
            expireConfirmations()
            confirmationNotice=when(confirmations.offer(receipt.issuedAt,pending,now)){
                SpellAudioSerialQueue.Admission.ACCEPTED->"O próximo som toca já, já."
                SpellAudioSerialQueue.Admission.EXPIRED->"O som do feitiço demorou e não tocou. O seu gesto valeu."
                SpellAudioSerialQueue.Admission.FULL->"Muitos sons ao mesmo tempo. O seu gesto valeu."
            }
            expireConfirmations();return
        }
        stop();confirmationNotice=""
        startConfirmation(pending)
    }
    private fun publishSpellVisual(record:CanonicalSpellRecord,security:SecurityContext,stillLive:(()->Boolean)?){
        if(closed||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY||stillLive?.invoke()==false)return
        val token=++visualSerial
        optionalVisualCue=OptionalSpellVisualCue(record.spell.id,security,token,
            SpellAvStartGate(spellAllowed&&AudioSafetyPolicy.gain(parentAudio.percent())>0f)){
            optionalVisualCue?.serial==token&&!closed&&
                authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY&&
                runCatching{stillLive?.invoke()!=false}.getOrDefault(false)
        }
        visualTimeout?.let(main::removeCallbacks)
        val timeout=Runnable{dismissOptionalVisual(token)}
        visualTimeout=timeout
        main.postDelayed(timeout,15_000L)
    }
    private fun playSpell(record:CanonicalSpellRecord,security:SecurityContext?,issuedAt:Long?,stillLive:(()->Boolean)?){
        if(closed||!spellAllowed||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY||stillLive?.invoke()==false)return
        val gain=AudioSafetyPolicy.gain(parentAudio.percent())
        if(gain<=0f){status="O som foi desligado por um adulto.";return}
        resetPlayback(preserveVisual=issuedAt!=null)
        activeConfirmation=issuedAt!=null
        sessionContext=security;spellGuard=stillLive;spellGain=gain
        val token=generation
        if(!live(token)){stop();return}
        val remaining=5000L
        speaking=true;status="Preparando o som...";deadline(token,remaining)
        try{
            pendingLookup=spellIo.submit{
                val file=runCatching{
                    // The master is authenticated against the canonical source identity and its own hash.
                    val entry=V3kAudioCatalogue.canonical(record.spell.id)?.takeIf{it.originalSha256==record.audioSha256} ?: return@runCatching null
                    masteredAudio.resolve(entry)
                }.getOrNull()
                main.post{
                    if(token!=generation||closed)return@post
                    pendingLookup=null
                    if(!live(token)||!spellAllowed){stop();status="O som parou.";return@post}
                    if(file==null){finishConfirmation("Este som não está no celular.");return@post}
                    prepareSpellFile(record,file,security,issuedAt,gain,token)
                }
            }
        }catch(_:Exception){finishConfirmation("Falha no áudio individual.")}
    }
    private fun prepareSpellFile(record:CanonicalSpellRecord,file:java.io.File,security:SecurityContext?,issuedAt:Long?,gain:Float,token:Long){
        if(!live(token)||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){stop();return}
        try{
            val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener({ change ->
                    if(token==generation&&change!=AudioManager.AUDIOFOCUS_GAIN){finishConfirmation("Áudio individual interrompido pelo foco.")}
                },main).build()
            if(audioManager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){finishConfirmation("Outro som está tocando no celular. Pare o outro som e tente de novo.");return}
            spellFocus=focus
            val audio=MediaPlayer();player=audio
            audio.setAudioAttributes(attributes);audio.setVolume(gain,gain)
            audio.setDataSource(file.absolutePath)
            audio.setOnPreparedListener{
                if(player!==audio||token!=generation)return@setOnPreparedListener
                val currentGain=minOf(gain,AudioSafetyPolicy.gain(parentAudio.percent()))
                if(!live(token)||!spellAllowed||currentGain<=0f||audio.duration !in 100..10000){
                    finishConfirmation("Confirmação sonora indisponível ou expirada.");return@setOnPreparedListener
                }
                val startAudio:()->Unit = start@{
                if(player!==audio||token!=generation||!live(token)||!spellAllowed)return@start
                val safeGain=minOf(currentGain,AudioSafetyPolicy.gain(parentAudio.percent()))
                if(safeGain<=0f){finishConfirmation("O som está desligado.");return@start}
                try{
                    audio.setVolume(safeGain,safeGain)
                    val requestedAt=SystemClock.elapsedRealtime()
                    audio.start()
                    if(issuedAt!=null) optionalVisualCue?.let{cue->
                        android.util.Log.i("MMBR_AV", "serial=${cue.serial} spell=${record.spell.id} audio_request_ms=$requestedAt audio_return_ms=${SystemClock.elapsedRealtime()}")
                    }
                    lastSpellPlayback=SpellPlaybackObservation((lastSpellPlayback?.count?:0L)+1L,
                        record.spell.id,issuedAt,requestedAt,startReturnedAt=SystemClock.elapsedRealtime())
                    observationGeneration=token
                    status=if(issuedAt==null)"Pronúncia individual: "+record.spell.name else "Gesto reconhecido: "+record.spell.name
                    deadline(token,audio.duration.toLong()+2000)
                }catch(_:Exception){finishConfirmation("Falha no áudio individual.")}
                }
                val cue=optionalVisualCue
                val gate=cue?.avGate
                if(issuedAt!=null&&cue!=null&&gate!=null){
                    deadline(token,4000L)
                    gate.audioReady(startAudio)
                    main.postDelayed({if(token==generation&&observationGeneration!=token) gate.audioFirst()},1500L)
                }else startAudio()
            }
            audio.setOnCompletionListener{if(player===audio&&token==generation){
                lastSpellPlayback=lastSpellPlayback?.copy(completed=true)
                if(activeConfirmation)completedConfirmationCount++
                finishConfirmation("Áudio individual encerrado.")
            }}
            audio.setOnErrorListener{_,_,_->if(player===audio&&token==generation){finishConfirmation("Falha no áudio individual.")};true}
            speaking=true;status="Preparando gravação individual."
            audio.prepareAsync()
        }catch(_:Exception){finishConfirmation("Falha no áudio individual.")}
    }
    /** Cinematic, prerecorded simulator feedback: no canonical gesture receipt, no physical actuation.
     * A single local playback channel preserves priority, stop, parental gain and revocation semantics. */
    internal fun playSimulationEffect(gesture:LabGesture,security:SecurityContext):Boolean =
        V3kAudioCatalogue.simulator(gesture)?.let{playV3kOptional(it,security,300..1600,20,false,CinematicGestureSound.asset(gesture))}?:false

    internal fun playHouseSelection(security:SecurityContext):Boolean =
        playV3kOptional(V3kAudioCatalogue.house,security,100..5000,20,false,
            "private_visual/houses/audio/ui_houseselection.mp3")

    internal fun previewCatalogueAlternative(entry:V3kAudioEntry,security:SecurityContext):Boolean {
        if(entry.kind!=V3kAudioKind.ALTERNATIVE||entry !in V3kAudioCatalogue.entries)return false
        return playV3kOptional(entry,security,100..10000,35,true,null)
    }

    /** Optional sound only. Canonical confirmation retains priority; never grants actuator access. */
    private fun playV3kOptional(entry:V3kAudioEntry,security:SecurityContext,durations:IntRange,
        cap:Int,supplemental:Boolean,fallbackAsset:String?):Boolean{
        if(closed||gestureConfirmationBusy||!V3kAudioCatalogue.authorizedOptional(spellAllowed,speaking,activeConfirmation,confirmations.size,
            authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY))return false
        val gain=AudioSafetyPolicy.gain(parentAudio.percent(),cap)
        if(gain<=0f)return false
        resetPlayback()
        sessionContext=security;spellGain=gain
        val token=generation
        supplementalPreviewActive=supplemental;speaking=true
        // A decorative sound never writes a status: each status can open a window over the child's result.
        fun tell(message:String){if(supplemental)status=message}
        tell("Preparando áudio local.")
        deadline(token,5000L,quiet=!supplemental)
        return try{
            pendingLookup=spellIo.submit{
                val file=masteredAudio.resolve(entry)
                main.post{
                    if(token!=generation||closed)return@post
                    pendingLookup=null
                    if(!live(token)||!spellAllowed){stop();return@post}
                    if(file==null&&fallbackAsset==null){stop();tell("Áudio alternativo indisponível.");return@post}
                    try{
                        val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(if(supplemental)AudioAttributes.CONTENT_TYPE_SPEECH else AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                        val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                            .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
                            .setOnAudioFocusChangeListener({change->
                                if(token==generation&&change!=AudioManager.AUDIOFOCUS_GAIN)stop()
                            },main).build()
                        if(audioManager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){stop();return@post}
                        spellFocus=focus
                        val audio=MediaPlayer();player=audio
                        audio.setAudioAttributes(attributes);audio.setVolume(gain,gain)
                        if(file!=null)audio.setDataSource(file.absolutePath)
                        else context.assets.openFd(checkNotNull(fallbackAsset)).use{fd->
                            audio.setDataSource(fd.fileDescriptor,fd.startOffset,fd.length)
                        }
                        audio.setOnPreparedListener{
                            if(player!==audio||token!=generation)return@setOnPreparedListener
                            val currentGain=minOf(gain,AudioSafetyPolicy.gain(parentAudio.percent(),cap))
                            if(!live(token)||!spellAllowed||currentGain<=0f||audio.duration !in durations){stop();return@setOnPreparedListener}
                            try{
                                audio.setVolume(currentGain,currentGain);audio.isLooping=false;audio.start()
                                tell("Áudio alternativo; não confirma feitiço.")
                                deadline(token,audio.duration.toLong()+1000,quiet=!supplemental)
                            }catch(_:Exception){stop()}
                        }
                        audio.setOnCompletionListener{if(player===audio&&token==generation)stop()}
                        audio.setOnErrorListener{_,_,_->if(player===audio&&token==generation){stop();tell("Falha no áudio local.")};true}
                        audio.prepareAsync();deadline(token,5000L,quiet=!supplemental)
                    }catch(_:Exception){stop();tell("Falha no áudio local.")}
                }
            }
            true
        }catch(_:Exception){stop();false}
    }
    /** Explicit optional MP3 preview, not a confirmation, and never interrupts one.
     * Caller verifies the selected hash off the UI thread before requesting playback. */
    internal fun previewSupplementalMedia(media:OpenCasterMediaPack.Media,security:SecurityContext):Boolean{
        if(closed||!spellAllowed||speaking||gestureConfirmationBusy||confirmations.size>0||
            authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY)return false
        val file=media.file
        val root=java.io.File(context.noBackupFilesDir,"opencaster_media_v1/"+OpenCasterMediaPack.MANIFEST_SHA256)
        if(file.parentFile!=root||!file.name.matches(Regex("[0-9a-f]{64}\\.mp3"))||
            !java.nio.file.Files.isRegularFile(file.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)||
            file.length() !in 1L..(256L*1024*1024))return false
        val gain=AudioSafetyPolicy.gain(parentAudio.percent())
        if(gain<=0f)return false
        resetPlayback()
        sessionContext=security;spellGain=gain
        val token=generation
        return try{
            val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener({change->
                    if(token==generation&&change!=AudioManager.AUDIOFOCUS_GAIN){stop();status="Áudio complementar interrompido pelo foco."}
                },main).build()
            if(audioManager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
                stop();status="Outro som está tocando no celular. Pare o outro som e tente de novo.";return false
            }
            spellFocus=focus
            val audio=MediaPlayer();player=audio
            audio.setAudioAttributes(attributes);audio.setVolume(gain,gain)
            audio.setDataSource(file.absolutePath)
            audio.setOnPreparedListener{
                if(player!==audio||token!=generation)return@setOnPreparedListener
                try{
                    val currentGain=minOf(gain,AudioSafetyPolicy.gain(parentAudio.percent()))
                    if(!live(token)||!spellAllowed||currentGain<=0f||audio.duration !in 100..120000){
                        stop();status="Áudio complementar bloqueado ou incompatível.";return@setOnPreparedListener
                    }
                    audio.setVolume(currentGain,currentGain);audio.isLooping=false;audio.start()
                    status="Áudio complementar; não é confirmação de feitiço."
                    deadline(token,audio.duration.toLong()+2000)
                }catch(_:Exception){stop();status="Falha no áudio complementar."}
            }
            audio.setOnCompletionListener{if(player===audio&&token==generation){stop();status="Áudio complementar encerrado."}}
            audio.setOnErrorListener{_,_,_->if(player===audio&&token==generation){stop();status="Falha no áudio complementar."};true}
            supplementalPreviewActive=true;speaking=true;status="Preparando áudio complementar."
            audio.prepareAsync();deadline(token,5000L)
            true
        }catch(_:Exception){stop();status="Falha no áudio complementar.";false}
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
                if(player===audio&&live(token)&&narrationAllowed){
                    val currentGain=minOf(gain,AudioSafetyPolicy.gain(parentAudio.percent()))
                    if(currentGain<=0f){stop();status="O som foi desligado por um adulto.";return@setOnPreparedListener}
                    audio.setVolume(currentGain,currentGain)
                    val duration=audio.duration
                    if(duration !in 100..90000){stop();status="Áudio local inválido";return@setOnPreparedListener}
                    try{audio.start();status="Narração pré-gravada offline";deadline(token,duration.toLong()+2000)}
                    catch(_:Exception){stop();status="Falha na reprodução offline"}
                }else if(player===audio&&token==generation){stop();status="O som parou."}
            }
            audio.setOnCompletionListener{if(player===audio&&token==generation){val authorized=live(token);val next=narrationFinished;stop();status=if(authorized)"Narração encerrada" else "O som parou.";if(authorized)next?.invoke()}}
            audio.setOnErrorListener{_,_,_->if(player===audio&&token==generation){stop();status="Falha na reprodução offline"};true}
            speaking=true;status="Preparando áudio offline";audio.prepareAsync();deadline(token,5000);true
        }catch(_:Exception){val failed=player;player=null;runCatching{failed?.release()};speaking=false;false}
    }
    fun speakText(text:String)=speakAuthorized(text,authority.securityContext())
    /** [finished] runs only when the reading reached its end: never after a stop, a failure or a timeout. */
    internal fun speakAuthorized(text:String,security:SecurityContext?,finished:(()->Unit)?=null){
        if(text.length !in 1..500)return
        if(closed)return
        if(gestureConfirmationBusy){confirmationNotice="Espere o som acabar.";return}
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){status="Contexto de áudio indisponível";return}
        stop()
        if(!narrationAllowed){status="Narração desativada. Consulte o texto.";return}
        val gain=AudioSafetyPolicy.gain(parentAudio.percent())
        if(gain<=0f){status="O som foi desligado por um adulto.";return}
        sessionContext=security
        val token=generation;narrationFinished=finished
        if(!live(token)){stop();status="Contexto de áudio indisponível";return}
        val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({change->
                if(token==generation&&change!=AudioManager.AUDIOFOCUS_GAIN){stop();status="A leitura parou porque outro som começou."}
            },main).build()
        if(audioManager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){stop();status="Outro som está tocando no celular. Pare o outro som e tente de novo.";return}
        spellFocus=focus
        if(playRecorded(text,token,gain))return
        // New catalogue editorial recordings are not authorized for synthetic
        // generation. The existing text remains accessible; never substitute
        // TTS for a missing canonical editorial clip or individual recording.
        if(text in NarrationContent.texts().values){stop();status="Gravação editorial indisponível. Consulte o texto.";return}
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
                override fun onDone(id:String?){main.post{if(token==generation&&id==utterance){val authorized=live(token)&&narrationAllowed;val next=narrationFinished;stop();status=if(authorized)"Narração encerrada" else "O som parou.";if(authorized)next?.invoke()}}}
                @Deprecated("Android callback") override fun onError(id:String?){main.post{if(token==generation&&id==utterance){stop();status="Narração local indisponível"}}}
            })
            speaking=true;status="Narração sintética local; pronúncia não revisada"
            val currentGain=minOf(gain,AudioSafetyPolicy.gain(parentAudio.percent()))
            if(currentGain<=0f){stop();status="O som foi desligado por um adulto.";return}
            val params=Bundle().apply{putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,currentGain)}
            if(!live(token)){stop();status="O som parou.";return}
            if(engine.speak(text,TextToSpeech.QUEUE_FLUSH,params,utterance)!=TextToSpeech.SUCCESS){stop();status="Narração local indisponível"}else deadline(token,speechLimit(text))
        }catch(_:Exception){stop();status="Falha na narração local"}
    }
}
/** Time for the slowest voice to read the whole text: a long tale is not cut in the middle. */
internal fun speechLimit(text:String)=20_000L+text.length*120L
