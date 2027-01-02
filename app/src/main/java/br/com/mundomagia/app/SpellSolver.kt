package br.com.mundomagia.app

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*

private class OpenSpell(val id: String, val steps: List<LabGesture>, val session: GestureSpellSession,
    val context: SecurityContext, val consumer: LocalTrainingSpellConsumer)

/**
 * Pick a spell by its drawing, draw it and the story goes on. Same session, recognizer and consumer
 * as the other virtual games; the last movement finishes by itself so a child has no extra button.
 */
@Composable
internal fun SpellSolver(
    profile: String, step: String, options: List<String>, enabled: Boolean, stopEpoch: Int, onStopAll: () -> Unit,
    minimum: Double, authority: ProtectedSessionAuthority, speech: LocalSpeechLab, onCast: (String, SecurityContext) -> Unit,
) {
    if (options.isEmpty()) return
    val view = LocalView.current
    var receipt by remember(profile, authority) { mutableStateOf<GestureAudioReceipt?>(null) }
    key(profile, step, options) {
        var open by remember { mutableStateOf<OpenSpell?>(null) }
        var count by remember { mutableIntStateOf(0) }
        var tries by remember { mutableIntStateOf(0) }
        var hint by remember { mutableStateOf<String?>(null) }
        val currentEnabled by rememberUpdatedState(enabled)
        fun close(message: String? = null) { open?.session?.cancel(); open = null; count = 0; tries = 0; hint = message }
        LaunchedEffect(stopEpoch, enabled) { if (open?.let { it.context.generation != stopEpoch || !enabled } == true) close("A magia parou. Escolha de novo.") }
        DisposableEffect(Unit) { onDispose { open?.session?.cancel() } }
        val busy = speech.gestureConfirmationBusy
        val current = open
        if (current == null) {
            GestureHint(hint)
            AccessibleSectionTitle("Que magia resolve?", large = false)
            if (busy) MagicGuidance("Espere o som acabar.")
            PictureGrid(options, if (options.size == 3) 3 else 2) { id ->
                SpellCard(id, enabled && !busy) {
                    if (speech.gestureConfirmationBusy) return@SpellCard
                    val previous = receipt; receipt = null
                    if (!authority.continueLocalGesture(previous, profile)) onStopAll()
                    val context = authority.securityContext()
                    val steps = CatalogueGuides.entries.getValue(id)
                    val session = if (context.profileId != profile) null else GestureSpellSession.official(authority, context, Source.SIMULATED,
                        SystemClock.elapsedRealtime(), minimum, setOf(id))
                    if (session == null) hint = "A magia não abriu. Tente de novo."
                    else {
                        hint = null; count = 0; tries = 0
                        open = OpenSpell(id, steps, session, context, LocalTrainingSpellConsumer(session.localEventSessionId, profile, setOf(id), context, authority))
                    }
                }
            }
        } else {
        AccessibleSectionTitle("Desenhe " + (SpellBook.byId(current.id)?.name ?: current.id), large = false)
        if (current.steps.size > 1) SpellGestureSymbol(current.steps, Modifier.fillMaxWidth().height(84.dp), done = count)
        val target = current.steps.getOrNull(count)
        if (target != null) key(current, count) {
            TouchTrainingPad(target, enabled && current.context.generation == stopEpoch, onStart = {}, onComplete = { points ->
                if (currentEnabled && open === current) {
                    val now = SystemClock.elapsedRealtime()
                    val trace = GestureTrace(profile, Source.SIMULATED, points, true)
                    val seen = current.session.identify(trace, now)
                    tries++
                    if (seen != target) hint = GestureCoach.hint(target, points, seen)
                    else if (!current.session.trace(trace, now)) close("A magia descansou. Escolha de novo.")
                    else if (count + 1 < current.steps.size) { count++; hint = "Muito bem! Agora faça o próximo." }
                    else {
                        val end = SystemClock.elapsedRealtime()
                        val event = current.session.finishLocalEvent(end)
                        val spell = current.consumer.consume(event, end)
                        close()
                        if (spell == null || authority.decisionForLocalContext(current.context) != PolicyDecision.LOCAL_ONLY) hint = "A magia parou. Escolha de novo."
                        else {
                            event?.audioReceipt?.takeIf { it.spellId == spell && it.context == current.context }?.let {
                                receipt = it
                                speech.confirmGesture(it)
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            }
                            onCast(spell, current.context)
                        }
                    }
                }
            })
        }
        GestureHint(hint)
        TouchSessionClock(current, tries, tries > 0) { close("A magia descansou. Escolha de novo.") }
        OutlinedButton(onClick = { close() }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Escolher outra magia") }
        // For whoever cannot draw: the same choice, without the movement.
        TextButton(onClick = { val id = current.id; close(); onStopAll(); onCast(id, authority.securityContext()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Fazer a magia sem desenhar") }
        }
    }
}
