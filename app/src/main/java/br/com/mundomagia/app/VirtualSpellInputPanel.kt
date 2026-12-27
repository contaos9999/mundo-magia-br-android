package br.com.mundomagia.app

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay

/** Touch input for a virtual game or rehearsal. It cannot dispatch physical commands. */
@Composable internal fun VirtualSpellInputPanel(
    profile: String,
    step: String,
    options: Set<String>,
    enabled: Boolean,
    stopEpoch: Int,
    onStopAll: () -> Unit,
    minimum: Double,
    authority: ProtectedSessionAuthority,
    speech: LocalSpeechLab? = null,
    onAnswer: (String, SecurityContext) -> Unit,
) {
    if (options.isEmpty()) return
    val view = LocalView.current
    // The owner is this composition; a round change may retain a completed receipt.
    // Navigation/profile change still revokes the central context in MainActivity.
    var retryReceipt by remember(profile,authority){mutableStateOf<GestureAudioReceipt?>(null)}
    key(profile, step, options) {
        var attempt by remember { mutableStateOf<GestureSpellSession?>(null) }
        var context by remember { mutableStateOf<SecurityContext?>(null) }
        var guideId by remember { mutableStateOf<String?>(null) }
        var count by remember { mutableIntStateOf(0) }
        val statusNotice=remember { NoticeState("") };var status by statusNotice
        var recognizedId by remember { mutableStateOf<String?>(null) }
        var recognizedGeneration by remember { mutableStateOf<Int?>(null) }
        val currentEnabled by rememberUpdatedState(enabled)
        val confirmationBusy = speech?.gestureConfirmationBusy == true

        fun clear() {
            attempt?.cancel()
            attempt = null
            context = null
            count = 0
        }

        LaunchedEffect(stopEpoch, enabled) {
            if (attempt != null && (context?.generation != stopEpoch || !enabled)) {
                clear()
                status = "Sessão encerrada."
            }
        }
        LaunchedEffect(attempt) {
            if (attempt != null) {
                delay(GestureSpellSession.SESSION_MS)
                clear()
                status = "Tempo encerrado. Tente novamente."
            }
        }
        DisposableEffect(Unit) { onDispose { attempt?.cancel() } }

        MagicGuidance("Pronunciar o encantamento é opcional. Use o movimento para responder no jogo.")
        if (confirmationBusy) MagicGuidance("Aguarde o som terminar para executar outro gesto.")
        val open = attempt
        if (open == null) {
            if (options.size <= 6) {
                FilterChip(guideId == null, { guideId = null }, label = { Text("Bruxo avançado") }, shape = MMBRControlShape, colors = MMBRChoiceColors())
                MMBROptionGrid(options.sorted()) { id ->
                    FilterChip(guideId == id, { guideId = id }, label = { Text("Aprendiz · " + SpellBook.byId(id)!!.name) }, shape = MMBRControlShape, colors = MMBRChoiceColors())
                }
            }
            OutlinedButton(enabled = enabled && !confirmationBusy, onClick = {
                if (speech?.gestureConfirmationBusy == true) return@OutlinedButton
                recognizedId=null;recognizedGeneration=null
                val previous=retryReceipt;retryReceipt=null
                if(!authority.continueLocalGesture(previous,profile))onStopAll()
                val original = authority.securityContext()
                attempt = if (original.profileId == profile) {
                    GestureSpellSession.official(authority, original, Source.SIMULATED,
                        SystemClock.elapsedRealtime(), minimum, options)
                } else null
                context = original
                status = if (attempt != null) "Faça os movimentos e finalize a sequência." else "Sessão indisponível."
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Responder com gesto na tela") }
        } else {
            val guide = guideId?.let { CatalogueGuides.entries[it]?.getOrNull(count) }
            val active = enabled && context?.generation == stopEpoch
            val consumer=remember(open,context){context?.let{LocalTrainingSpellConsumer(open.localEventSessionId,profile,options,it,authority)}}
            key(count) {
                if (count < 3) TouchTrainingPad(guide, active && (guideId == null || guide != null), onStart = {}, onComplete = { points ->
                    if (currentEnabled && attempt === open &&
                        open.trace(GestureTrace(profile, Source.SIMULATED, points, true), SystemClock.elapsedRealtime())
                    ) {
                        count++
                    } else {
                        clear()
                        status = "Movimento recusado. Inicie uma nova tentativa."
                    }
                })
            }
            OutlinedButton(enabled = active && count > 0 && !confirmationBusy, onClick = {
                if (speech?.gestureConfirmationBusy == true) return@OutlinedButton
                val original = context
                val now=SystemClock.elapsedRealtime()
                val event=open.finishLocalEvent(now)
                val result = consumer?.consume(event,now)
                clear()
                status = if (result != null) "Gesto reconhecido." else "Sequência incompleta ou desconhecida."
                if (result != null && original != null && currentEnabled &&
                    authority.decisionForLocalContext(original) == PolicyDecision.LOCAL_ONLY
                ) {
                    event?.audioReceipt?.takeIf{it.spellId==result&&it.context==original}?.let{
                        retryReceipt=it
                        recognizedId=result;recognizedGeneration=original.generation
                        speech?.confirmGesture(it)
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    }
                    onAnswer(result, original)
                }
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Finalizar sequência") }
            TextButton(onClick = { clear(); status = "Tentativa cancelada." }) { Text("Cancelar gesto") }
        }
        NoticeText(status,revision=statusNotice.revision,persistent=attempt!=null&&status=="Faça os movimentos e finalize a sequência.")
        if(recognizedGeneration==stopEpoch)recognizedId?.let{CanonicalSpellVisualFeedback(it)}
    }
}
