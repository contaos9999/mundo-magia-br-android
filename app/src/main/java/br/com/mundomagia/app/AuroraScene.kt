package br.com.mundomagia.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.CompanionProgress
import br.com.mundomagia.domain.CompanionRewards
import br.com.mundomagia.domain.LocalMedal
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Gold = Color(0xFFFFD27E)
private val Feather = Color(0xFFCFA877)
private val Belly = Color(0xFFF3E3BC)
private val WingColor = Color(0xFFA9713F)
private val Ink = Color(0xFF14243B)

/** Aurora at 0..1 of joy. What she wears tells the level: scarf, compass, glasses, stars and crown. */
private fun DrawScope.aurora(center: Offset, span: Float, phase: Float, joy: Float, happy: Boolean, level: Int) {
    val hop = sin(joy * PI.toFloat())
    val p = Pen(this, center - Offset(0f, hop * span * .06f), span / 100f)
    val wave = sin(phase * 2 * PI.toFloat())
    val flap = if (joy > 0f && joy < 1f) sin(joy * 6 * PI.toFloat()) else 0f
    drawOval(Color(0x55000000), Offset(center.x - span * .22f, center.y + span * .43f), androidx.compose.ui.geometry.Size(span * .44f, span * .05f))
    if (level >= 5) repeat(7) { i ->
        val a = (i / 7f + phase * .5f) * 2 * PI.toFloat()
        p.star(Gold.copy(alpha = .55f + .4f * sin(a + phase * 6f)), 48f * cos(a), -2f + 44f * sin(a), 4f)
    }
    p.shape(WingColor, -10f, 34f, 10f, 34f, 5f, 48f, -5f, 48f)
    p.oval(Feather, 0f, 8f, 52f, 68f + wave); p.oval(Belly, 0f, 18f, 32f, 42f)
    repeat(3) { row -> repeat(3) { i -> p.arc(WingColor.copy(alpha = .45f), -9f + i * 9f, 10f + row * 9f, 3.5f, 20f, 140f, 1.4f) } }
    p.shape(Feather, -24f, -14f, -23f, -40f - 2f * wave, -5f, -24f); p.shape(Feather, 24f, -14f, 23f, -40f - 2f * wave, 5f, -24f)
    val spread = hop * 14f + flap * 8f * hop
    p.shape(WingColor, -22f, -4f, -31f - spread, 6f - spread, -30f - spread * 1.4f, 30f - spread * 1.8f, -20f, 32f)
    p.shape(WingColor, 22f, -4f, 31f + spread, 6f - spread, 30f + spread * 1.4f, 30f - spread * 1.8f, 20f, 32f)
    val smile = happy || hop > .25f
    if (smile) { p.arc(Ink, -11f, -6f, 7f, 200f, 140f, 3f); p.arc(Ink, 11f, -6f, 7f, 200f, 140f, 3f) }
    else {
        val open = if (phase in .46f..0.5f || phase in .92f..0.95f) 2f else 19f
        p.oval(Color.White, -11f, -8f, 19f, open); p.oval(Color.White, 11f, -8f, 19f, open)
        if (open > 2f) {
            val look = 2f * sin(phase * 2 * PI.toFloat() + 1f)
            p.dot(Ink, -11f + look, -8f, 5.5f); p.dot(Ink, 11f + look, -8f, 5.5f)
            p.dot(Color.White, -13f + look, -10.5f, 1.6f); p.dot(Color.White, 9f + look, -10.5f, 1.6f)
        }
    }
    p.dot(Color(0x66E98A8A), -20f, 1f, 4f); p.dot(Color(0x66E98A8A), 20f, 1f, 4f)
    p.shape(Color(0xFFE79B2F), -4f, -1f, 4f, -1f, 0f, 8f)
    if (level >= 2) {
        p.shape(Color(0xFFD9606A), -21f, 8f, 21f, 8f, 18f, 15f, -18f, 15f)
        p.shape(Color(0xFFB94650), 8f, 13f, 17f, 13f, 19f + 2f * wave, 34f, 10f + 2f * wave, 33f)
    }
    if (level >= 3) { p.dot(Gold, -7f, 24f, 6.5f); p.dot(Ink, -7f, 24f, 4.8f); p.line(Color(0xFFD9606A), -7f, 24f, -7f + 3.4f * cos(phase * 6.28f), 24f + 3.4f * sin(phase * 6.28f), 1.4f) }
    if (level >= 4) { p.ring(Gold, -11f, -8f, 11f, 1.8f); p.ring(Gold, 11f, -8f, 11f, 1.8f); p.line(Gold, -1f, -8f, 1f, -8f, 1.8f) }
    if (level >= 6) p.shape(Gold, -14f, -30f, -16f, -46f, -7f, -37f, 0f, -49f, 7f, -37f, 16f, -46f, 14f, -30f)
    repeat(3) { i -> p.line(Color(0xFFE79B2F), -12f + i * 3.5f, 41f, -13f + i * 4f, 46f, 2.4f); p.line(Color(0xFFE79B2F), 5f + i * 3.5f, 41f, 5f + i * 4f, 46f, 2.4f) }
}

/** Touch her and she hops, opens her wings and says something. */
@Composable
internal fun AuroraScene(progress: CompanionProgress) {
    val motion = LocalMagicMotion.current
    val phase = scenePhase(motion, 5_200, still = .25f)
    val joy = remember { Animatable(1f) }
    var touches by remember { mutableIntStateOf(0) }
    val sayings = remember(progress.level) {
        listOf(progress.message, "Que bom te ver!", "Hu-hu! Isso faz cócegas!", "Vamos fazer uma magia?", "Cada brincadeira me ajuda a crescer.")
    }
    LaunchedEffect(touches) { if (touches > 0 && motion) { joy.snapTo(0f); joy.animateTo(1f, tween(1_100)) } }
    val shape = RoundedCornerShape(20.dp)
    Canvas(
        Modifier.fillMaxWidth().height(270.dp).clip(shape).border(2.dp, Color(0xFFB89A58), shape)
            .clickable(role = Role.Button, onClickLabel = "Fazer carinho") { touches++ }
            .semantics { contentDescription = "Aurora, a coruja mágica"; stateDescription = progress.stage },
    ) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1636), Color(0xFF2A3A78), Color(0xFF1A2550))))
        repeat(30) { i -> drawCircle(Color.White.copy(alpha = .25f + .3f * (i % 3) / 2f), (1 + i % 2).dp.toPx() * .6f, Offset(size.width * (i * 37 % 100) / 100f, size.height * .7f * (i * 53 % 100) / 100f)) }
        val moon = Offset(size.width * .82f, size.height * .2f)
        drawCircle(Color(0x33FFF4D6), 34.dp.toPx(), moon); drawCircle(Color(0xFFFFF4D6), 22.dp.toPx(), moon); drawCircle(Color(0xFF1C2A5E), 19.dp.toPx(), moon + Offset(9.dp.toPx(), -5.dp.toPx()))
        val branch = size.height * .9f
        drawLine(Color(0xFF4A2F1B), Offset(0f, branch + 8.dp.toPx()), Offset(size.width, branch - 4.dp.toPx()), 15.dp.toPx())
        drawLine(Color(0xFF6E4526), Offset(0f, branch + 4.dp.toPx()), Offset(size.width, branch - 8.dp.toPx()), 5.dp.toPx())
        listOf(.08f, .2f, .84f, .95f).forEachIndexed { i, x -> drawOval(Color(0xFF4F9A5B), Offset(size.width * x, branch - (16 + i % 2 * 8).dp.toPx()), androidx.compose.ui.geometry.Size(26.dp.toPx(), 13.dp.toPx())) }
        val heart = Offset(size.width / 2f, size.height * .47f)
        drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = .28f), Color.Transparent), heart, size.height * .6f), size.height * .6f, heart)
        aurora(heart, size.height * .86f, phase.value, joy.value, !motion && touches % 2 == 1, progress.level)
        if (joy.value < 1f) repeat(14) { i ->
            val a = i * PI.toFloat() / 7
            star(heart + Offset(cos(a), sin(a)) * (size.height * (.2f + .4f * joy.value)), 7.dp.toPx() * (1.2f - joy.value), Gold.copy(alpha = 1f - joy.value))
        }
        floatingDust(phase.value, 12)
    }
    StoryText(sayings[touches % sayings.size])
}

/** Medals on wooden shelves. Touch one to read how it is won. */
@Composable
internal fun MedalShelf(progress: CompanionProgress, medals: List<LocalMedal> = CompanionRewards.catalog) {
    var open by remember { mutableStateOf<LocalMedal?>(null) }
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    fun won(m: LocalMedal) = m in progress.medals || m in progress.archivedMedals
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (scale >= 1.6f || maxWidth < 200.dp) 1 else if (scale >= 1.2f || maxWidth < 300.dp) 2 else 3
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            medals.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { m ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Ver a medalha") { open = if (open == m) null else m }
                            .semantics(mergeDescendants = true) { stateDescription = if (won(m)) "Conquistada" else "Ainda não conquistada" }.padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            MagicAchievementSeal(won(m))
                            Text(m.title, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = if (won(m)) Gold else Color(0xFFB8C3D6))
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Canvas(Modifier.fillMaxWidth().height(14.dp).clearAndSetSemantics { }) {
                    drawRect(Color(0xFF8A5A33), size = androidx.compose.ui.geometry.Size(size.width, size.height * .6f))
                    drawRect(Color(0xFF4A2F1B), Offset(0f, size.height * .6f), androidx.compose.ui.geometry.Size(size.width, size.height * .4f))
                }
                open?.takeIf { it in row }?.let { m ->
                    GestureHint((if (m in progress.medals) "Conquistada! " else if (m in progress.archivedMedals) "Conquistada em um duelo antigo. " else "Como ganhar: ") + m.description)
                }
            }
        }
    }
}
