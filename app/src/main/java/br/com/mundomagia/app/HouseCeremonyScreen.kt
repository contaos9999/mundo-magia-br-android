package br.com.mundomagia.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import br.com.mundomagia.domain.HouseCeremony
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The light of each house in the goblet. */
internal fun houseLight(house: String) = when (house) {
    "gryffindor" -> Color(0xFFFF6A3D)
    "hufflepuff" -> Color(0xFFFFCB45)
    "ravenclaw" -> Color(0xFF5FA8FF)
    "slytherin" -> Color(0xFF4FE38A)
    else -> Color(0xFFB9A8FF)
}

private val answerPictures = mapOf(
    "Correr e explorar" to AdventurePicture.MAP, "Descobrir coisas novas" to AdventurePicture.GLASS,
    "Ajudar os amigos" to AdventurePicture.LANTERN, "Inventar um plano" to AdventurePicture.OPENBOOK,
    "Chamo um amigo" to AdventurePicture.OWL, "Acho outro caminho" to AdventurePicture.STAIRS,
    "Abro com coragem" to AdventurePicture.DOOR, "Procuro uma pista" to AdventurePicture.KEY,
    "A luz da lua" to AdventurePicture.MOON, "A luz do jardim" to AdventurePicture.GARDEN,
    "A luz da estrela" to AdventurePicture.STAR, "A luz do farol" to AdventurePicture.LIGHTHOUSE)

private val Goblet = Offset(.500f, .575f)

/** The goblet asks, thinks and shows a house. [onHouse] only runs when the wizard says yes. */
@Composable
internal fun HouseCeremonyDialog(onHouse: (String) -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        MagicSceneHold()
        HouseCeremonyScreen(LocalMagicMotion.current, LocalMagicEmergency.current, onHouse, onClose)
    }
}

@Composable
internal fun HouseCeremonyScreen(motion: Boolean, onEmergencyStop: (() -> Unit)?, onHouse: (String) -> Unit, onClose: () -> Unit) {
    var started by rememberSaveable { mutableStateOf(false) }
    var answers by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    val house = HouseCeremony.house(answers)
    val turn = scenePhase(motion, 9_000, still = .3f)
    val burst = remember { Animatable(if (revealed) 1f else 0f) }
    LaunchedEffect(house) {
        if (house == null || revealed) return@LaunchedEffect
        delay(if (motion) 2_800 else 700)
        revealed = true
    }
    LaunchedEffect(revealed) { if (revealed && motion) burst.animateTo(1f, tween(1_100, easing = FastOutSlowInEasing)) else burst.snapTo(if (revealed) 1f else 0f) }
    Box(Modifier.fillMaxSize().testTag("house-ceremony")) {
        CastlePicture(R.drawable.castle_ceremony, Modifier.matchParentSize(), motion) { phase -> ceremonyLife(phase) }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            ribbons(turn.value, answers, house.takeIf { revealed }, burst.value)
            if (revealed && house != null) drawRect(Brush.verticalGradient(listOf(houseColor(house).copy(alpha = .55f * burst.value), Color.Transparent, CastleNight.copy(alpha = .8f * burst.value))))
        }
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to CastleNight.copy(alpha = .5f), .2f to Color.Transparent, .62f to Color.Transparent, 1f to CastleNight.copy(alpha = .8f)))
            .safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                OutlinedButton(onClose) { Text("Sair da cerimônia") }
                if (onEmergencyStop != null) AccessibleEmergencyStop { onEmergencyStop(); onClose() }
            }
            val asked = HouseCeremony.questions.getOrNull(answers.size)
            CastlePage(Modifier.weight(1f), above = {
                if (revealed && house != null) HouseReveal(house, burst.value)
                else CastleTitle("A cerimônia da casa")
            }) {
                when {
                    !started -> {
                        CastleLine("O cálice vai mostrar a sua casa. Chegue perto.")
                        CastleGoldButton("Descobrir minha casa") { started = true }
                    }
                    asked != null -> {
                        Surface(shape = RoundedCornerShape(18.dp), color = Color(0xE60B0E26), contentColor = Color.White) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp)) {
                                MagicProgressTrack("Pergunta ${answers.size + 1} de ${HouseCeremony.questions.size}", answers.size, HouseCeremony.questions.size)
                                StoryText(asked.text, asked.text + " " + asked.answers.joinToString(". ") { it.text })
                                PictureGrid(asked.answers) { answer ->
                                    PictureCard(answer.text, { answers = answers + answer.house }) {
                                        PictureTile(answerPictures.getValue(answer.text), Modifier.fillMaxWidth().height(62.dp))
                                    }
                                }
                            }
                        }
                    }
                    !revealed -> Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { CastleLine("O cálice está pensando...") }
                    house != null -> {
                        CastleGoldButton("Esta é a minha casa") { onHouse(house); onClose() }
                        OutlinedButton({ revealed = false; answers = emptyList() }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Perguntar de novo") }
                        OutlinedButton(onClose, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Quero escolher eu mesmo") }
                    }
                }
            }
        }
    }
}

@Composable
private fun HouseReveal(house: String, grown: Float) {
    val option = houseOptions.first { it.id == house }
    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = grown; scaleX = .6f + .4f * grown; scaleY = scaleX }
        .background(Brush.radialGradient(listOf(CastleNight.copy(alpha = .85f), CastleNight.copy(alpha = .6f), Color.Transparent))), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(restorationHousePainter(option.crest), null, Modifier.size(190.dp))
        Text(option.label, Modifier.fillMaxWidth().semantics { heading(); liveRegion = LiveRegionMode.Polite }, color = CastleLight, textAlign = TextAlign.Center, style = MaterialTheme.typography.displaySmall)
        CastleLine(HouseCeremony.line(house))
    }
}

private fun DrawScope.ceremonyLife(phase: Float) {
    val frame = pictureFrame(size)
    val cup = Offset(frame.left + frame.width * Goblet.x, frame.top + frame.height * Goblet.y)
    val breath = .5f + .5f * sin(phase * 22f * PI.toFloat())
    drawCircle(Brush.radialGradient(listOf(Color(0xFF9FC4FF).copy(alpha = .30f + .18f * breath), Color.Transparent), cup, frame.width * .22f), frame.width * .22f, cup, blendMode = BlendMode.Plus)
    floatingDust(phase * 3f % 1f, 24)
}

/** Four ribbons of light leave the goblet. Each answer feeds the one of its house; in the end only one stays. */
private fun DrawScope.ribbons(turn: Float, answers: List<String>, chosen: String?, grown: Float) {
    val frame = pictureFrame(size)
    val cup = Offset(frame.left + frame.width * Goblet.x, frame.top + frame.height * Goblet.y)
    houseOptions.forEachIndexed { i, option ->
        val fed = answers.count { it == option.id }
        val strength = when (chosen) { null -> .55f + .15f * fed; option.id -> 1f; else -> (1f - grown) * .5f }
        if (strength <= 0f) return@forEachIndexed
        val light = houseLight(option.id)
        val spread = frame.width * (.20f + .05f * fed + if (chosen == option.id) .14f * grown else 0f)
        val path = Path()
        for (k in 0..44) {
            val t = k / 44f
            val angle = (i / 4f + turn + t * .95f) * 2f * PI.toFloat()
            val reach = spread * t
            val at = Offset(cup.x + cos(angle) * reach, cup.y - t * frame.height * .21f + sin(angle) * reach * .32f)
            if (k == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
        }
        drawPath(path, light.copy(alpha = .22f * strength), style = Stroke((11 + 3 * fed).dp.toPx(), cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        drawPath(path, light.copy(alpha = .95f * strength), style = Stroke((2.4f + .8f * fed).dp.toPx(), cap = StrokeCap.Round))
        repeat(9) { k ->
            val t = (k / 9f + turn * 3f) % 1f
            val angle = (i / 4f + turn + t * .95f) * 2f * PI.toFloat() + .25f
            drawCircle(light.copy(alpha = (1f - t) * strength), (1.5f + k % 3).dp.toPx(), Offset(cup.x + cos(angle) * spread * t * 1.1f, cup.y - t * frame.height * .23f + sin(angle) * spread * t * .35f))
        }
    }
}
