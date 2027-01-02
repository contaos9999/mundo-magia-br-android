package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val StarGold = Color(0xFFFFD27E)
internal const val STARS_PER_MOVEMENT = 5

/** One star for each accepted drawing of the movement, up to five. */
internal fun movementStars(successes: Int) = successes.coerceIn(0, STARS_PER_MOVEMENT)

internal fun movementTitle(gesture: LabGesture) = gesture.ptName().replaceFirstChar { it.uppercase() }

internal fun recognizeTouch(profile: String, points: List<Point>, minimum: Double): Candidate {
    val now = SystemClock.elapsedRealtime()
    val calibration = MotionCalibrator.calibrate(profile, Source.SIMULATED, TrajectoryRecognizer.stillFixture(now))
    return TrajectoryRecognizer.recognize(GestureTrace(profile, Source.SIMULATED, points, true), calibration, now, minimum)
}

/** The latest trainings guide the professor; the stars count every success, however old. */
internal class TrainingHistory(val recent: List<PracticeRow>, private val totals: Map<String, Int>, val failed: Boolean = false) {
    fun successesOf(gesture: LabGesture) = totals[gesture.id] ?: 0
}

/** Saved trainings of the profile, reloaded whenever [attempts] changes. Null while loading. */
@Composable
internal fun rememberTrainingHistory(db: LocalDatabase, profileId: String, attempts: Int): TrainingHistory? {
    var history by remember(profileId) { mutableStateOf<TrainingHistory?>(null) }
    LaunchedEffect(profileId, attempts) {
        try { history = TrainingHistory(db.dao().recentPractice(profileId), db.dao().successesByMovement(profileId).associate { it.gestureId to it.total }) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (history == null) history = TrainingHistory(emptyList(), emptyMap(), failed = true) }
    }
    return history
}

private const val HISTORY_FAILED = "Não consegui abrir as suas estrelas. Elas continuam guardadas."

/** First level of the practice: see one movement, copy it, earn a star. */
@Composable
internal fun MovementTrainingPanel(
    db: LocalDatabase,
    profile: ProfileRow,
    attempts: Int,
    enabled: Boolean,
    minimum: Double,
    authority: ProtectedSessionAuthority,
    suggested: String?,
    onStart: () -> Unit,
    onRecorded: suspend (SecurityContext) -> Unit,
) {
    val history = rememberTrainingHistory(db, profile.id, attempts)
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable(profile.id, suggested) { mutableStateOf(suggested) }
    var saving by remember(profile.id) { mutableStateOf(false) }
    var hint by remember(profile.id, chosen) { mutableStateOf<String?>(null) }
    var done by remember(profile.id, chosen) { mutableStateOf(false) }
    val target = LabGesture.entries.firstOrNull { it.id == chosen }
    if (target == null) {
        AccessibleSectionTitle("Escolha um movimento", large = false)
        // The professor keeps its place while the history loads, so nothing jumps under the finger.
        if (history?.failed == true) MagicGuidance(HISTORY_FAILED)
        history?.recent.orEmpty().let { rows ->
            val plan = AdaptiveCoach.recommend(rows.mapNotNull { r ->
                LabGesture.entries.firstOrNull { it.id == r.gestureId }?.let { PracticeObservation(it, r.accepted) }
            })
            MagicGuidance(if (rows.isEmpty()) "O professor diz: comece pelo movimento para cima." else "O professor diz: vamos treinar " + plan.gesture.ptName() + "?")
            Button(enabled = history != null, onClick = { chosen = plan.gesture.id }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Treinar " + plan.gesture.ptName()) }
        }
        MovementGallery(history) { chosen = it.id }
        return
    }
    AccessibleSectionTitle("Movimento: " + target.ptName(), large = false)
    StarRow(movementStars(history?.successesOf(target) ?: 0))
    TouchTrainingPad(target, enabled && !saving, onStart = onStart, onComplete = { points ->
        if (!saving) {
            saving = true
            val result = recognizeTouch(profile.id, points, minimum)
            val security = authority.securityContext()
            val accepted = LocalTutor.assessAuthorized(target, result, minimum, false, profile.id, authority, security).verdict == TutorVerdict.ACCEPTED
            scope.launch {
                try {
                    check(ProfileSnapshots.recordAuthorized(db, PracticeRow(UUID.randomUUID().toString(), profile.id, target.id, accepted, true, System.currentTimeMillis()), authority, security))
                    onRecorded(security)
                    done = accepted
                    hint = if (accepted) null else GestureCoach.hint(target, points, LabGesture.entries.firstOrNull { it.id == result.spellId })
                } catch (e: CancellationException) { throw e } catch (_: Exception) {
                    done = false; hint = "Não consegui guardar este treino. Tente de novo."
                } finally { saving = false }
            }
        }
    }, onWand = { gesture, points ->
        if (!saving) {
            val security = authority.securityContext()
            if (gesture != target) { done = false; hint = GestureCoach.hint(target, points, gesture) }
            else {
                saving = true
                scope.launch {
                    try {
                        check(ProfileSnapshots.recordWandAuthorized(db, listOf(target), UUID.randomUUID().toString(), authority, security))
                        onRecorded(security)
                        done = true; hint = null
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        done = false; hint = "Não consegui guardar este treino. Tente de novo."
                    } finally { saving = false }
                }
            }
        }
    })
    if (done) GestureHint("Muito bem! Você fez o movimento.") else GestureHint(hint)
    if (done) Button(onClick = {
        chosen = LabGesture.entries[(target.ordinal + 1) % LabGesture.entries.size].id
    }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Próximo movimento") }
    OutlinedButton(onClick = { chosen = null }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Ver todos os movimentos") }
}

@Composable
private fun MovementGallery(history: TrainingHistory?, onOpen: (LabGesture) -> Unit) {
    MovementCards { gesture ->
        MovementCard(gesture, "Treinar", history?.successesOf(gesture) ?: 0, { onOpen(gesture) }) {
            SpellGestureSymbol(listOf(gesture), Modifier.fillMaxWidth().height(104.dp).clearAndSetSemantics { })
        }
    }
}

/** Each movement is a constellation with its own shape. Only saved trainings light the stars. */
@Composable
internal fun MovementStarMap(db: LocalDatabase, profile: ProfileRow, attempts: Int, onTrain: (LabGesture) -> Unit) {
    val history = rememberTrainingHistory(db, profile.id, attempts)
    AccessibleSectionTitle("Seu mapa de estrelas", large = false)
    MagicGuidance("Cada acerto acende uma estrela. Toque em um desenho para treinar.",
        details = "O mapa conta os treinos guardados neste perfil. Versões antigas do aplicativo tinham botões que gravavam acertos prontos, e eles não podem ser separados dos treinos reais.")
    if (history == null) return
    if (history.failed) { MagicGuidance(HISTORY_FAILED); return }
    val lit = LabGesture.entries.sumOf { movementStars(history.successesOf(it)) }
    val total = LabGesture.entries.size * STARS_PER_MOVEMENT
    MagicProgressTrack("$lit de $total estrelas acesas", lit, total)
    MovementCards { gesture ->
        val successes = history.successesOf(gesture)
        MovementCard(gesture, "Treinar", successes, { onTrain(gesture) }) {
            Constellation(gesture, movementStars(successes), Modifier.fillMaxWidth().height(116.dp))
        }
    }
}

@Composable
private fun MovementCards(card: @Composable (LabGesture) -> Unit) {
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 240.dp || scale >= 1.6f) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LabGesture.entries.chunked(columns).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { Box(Modifier.weight(1f)) { card(it) } }
                }
            }
        }
    }
}

@Composable
private fun MovementCard(gesture: LabGesture, action: String, successes: Int, onClick: () -> Unit, picture: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF1B2F5C), Color(0xFF0A1730))))
        .border(1.dp, Color(0xFFB89A58), shape)
        .clickable(role = Role.Button, onClickLabel = action + " " + gesture.ptName(), onClick = onClick)
        .padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        picture()
        Text(movementTitle(gesture), style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
        Text(when (successes) { 0 -> "Ainda sem estrelas"; 1 -> "1 acerto"; else -> "$successes acertos" },
            style = MaterialTheme.typography.bodySmall, color = StarGold, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StarRow(lit: Int) {
    val spoken = "$lit de $STARS_PER_MOVEMENT estrelas"
    Canvas(Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = spoken }) {
        repeat(STARS_PER_MOVEMENT) { i ->
            val at = Offset(center.x + (i - (STARS_PER_MOVEMENT - 1) / 2f) * 44.dp.toPx(), center.y)
            if (i < lit) objectGlow(at, 24.dp.toPx(), .45f)
            objectArt(if (i < lit) R.drawable.obj_star_gold else R.drawable.obj_star_dim, at, 40.dp.toPx())
        }
    }
}

/** Decoration: the number of correct drawings is always written next to it. */
@Composable
internal fun Constellation(gesture: LabGesture, lit: Int, modifier: Modifier = Modifier) {
    val glow = scenePhase(LocalMagicMotion.current && lit > 0, 1_800, androidx.compose.animation.core.RepeatMode.Reverse, still = .6f)
    Canvas(modifier.clearAndSetSemantics { }) {
        repeat(18) { i ->
            drawCircle(Color.White.copy(alpha = .22f), (1 + i % 2).dp.toPx() * .6f,
                Offset(size.width * ((i * 37 % 100) / 100f), size.height * ((i * 61 % 100) / 100f)))
        }
        val line = gesturePoints(gesture, center, size.minDimension * .68f)
        // A closed circle would put the last star over the first one.
        val reach = if (gesture == LabGesture.CIRCLE) .8f else 1f
        val places = List(STARS_PER_MOVEMENT) { pointAlong(line, it * reach / (STARS_PER_MOVEMENT - 1)) }
        line.zipWithNext().forEach { (a, b) -> drawLine(StarGold.copy(alpha = .28f), a, b, 1.5.dp.toPx(), StrokeCap.Round) }
        places.forEachIndexed { i, at ->
            if (i < lit) {
                objectGlow(at, 17.dp.toPx(), .25f + .45f * glow.value)
                objectArt(R.drawable.obj_star_gold, at, 23.dp.toPx())
            } else objectArt(R.drawable.obj_star_dim, at, 15.dp.toPx())
        }
    }
}
