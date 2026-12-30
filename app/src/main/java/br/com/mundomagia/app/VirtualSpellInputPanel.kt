package br.com.mundomagia.app

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import br.com.mundomagia.domain.*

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
        var picked by remember { mutableStateOf<LabGesture?>(null) }
        var hint by remember { mutableStateOf<String?>(null) }
        var tries by remember { mutableIntStateOf(0) }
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
            picked = null
            hint = null
            tries = 0
        }

        LaunchedEffect(stopEpoch, enabled) {
            if (attempt != null && (context?.generation != stopEpoch || !enabled)) {
                clear()
                status = "Sessão encerrada."
            }
        }
        DisposableEffect(Unit) { onDispose { attempt?.cancel() } }

        if (attempt == null) MagicGuidance("Faça a magia passando o dedo na tela.")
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
            val moves = remember(open, count) { open.nextMoves() }
            val target = guide ?: picked
            GestureHint(hint)
            TouchSessionClock(open, tries, tries > 0) { clear(); status = "A magia descansou. Toque no botão para tentar de novo." }
            open.formed()?.let { id -> if (options.size > 6) MagicGuidance("Você já formou " + SpellBook.byId(id)?.name + "! Finalize ou continue.") }
            if (guideId == null && moves.isNotEmpty()) {
                // Once chosen, the drawing area takes the place of the gallery.
                if (picked == null) {
                    AccessibleSectionTitle("Escolha o movimento", large = false)
                    PersonalGestureGrid(null, active, moves) { picked = it; hint = null; tries++ }
                } else TextButton(onClick = { picked = null; hint = null; tries++ }) { Text("Escolher outro movimento") }
            }
            key(count) {
                if (moves.isNotEmpty()) TouchTrainingPad(target, active && (guideId == null || guide != null), onStart = {}, onComplete = { points ->
                    val now = SystemClock.elapsedRealtime()
                    val trace = GestureTrace(profile, Source.SIMULATED, points, true)
                    val seen = if (currentEnabled && attempt === open) open.identify(trace, now) else null
                    tries++
                    if (!currentEnabled || attempt !== open) Unit
                    else if (seen == null || (target != null && seen != target)) hint = GestureCoach.hint(target, points, seen)
                    else if (seen !in moves) hint = "Esse movimento não combina agora. Escolha um dos desenhos."
                    else if (open.trace(trace, now)) { hint = null; picked = null; count++ }
                    else { clear(); status = "A magia descansou. Toque no botão para tentar de novo." }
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
