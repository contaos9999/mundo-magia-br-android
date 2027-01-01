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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.CompanionProgress
import br.com.mundomagia.domain.CompanionRewards
import br.com.mundomagia.domain.LocalMedal
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val Gold = Color(0xFFFFD27E)

/** Touch her and she hops, opens her wings and says something. */
@Composable
internal fun AuroraScene(progress: CompanionProgress) {
    val motion = LocalMagicMotion.current
    val phase = scenePhase(motion, 7_000, still = .2f)
    val joy = remember { Animatable(1f) }
    val art = auroraArt(progress.level)
    val place = castlePicture(R.drawable.castle_library)
    var touches by remember { mutableIntStateOf(0) }
    val sayings = remember(progress.level) {
        listOf(progress.message, "Que bom te ver!", "Hu-hu! Isso faz cócegas!", "Vamos fazer uma magia?", "Cada brincadeira me ajuda a crescer.")
    }
    LaunchedEffect(touches) { if (touches > 0 && motion) { joy.snapTo(0f); joy.animateTo(1f, tween(1_300)) } }
    val shape = RoundedCornerShape(20.dp)
    Canvas(
        Modifier.fillMaxWidth().height(270.dp).clip(shape).border(2.dp, Color(0xFFB89A58), shape)
            .clickable(role = Role.Button, onClickLabel = "Fazer carinho") { touches++ }
            .semantics { contentDescription = "Aurora, a coruja mágica"; stateDescription = progress.stage },
    ) {
        if (place == null) drawRect(CastleNight)
        else {
            // The part of the library that fits behind her, far away and darker.
            val wide = place.width * .8f; val high = (wide * size.height / size.width)
            drawImage(place, IntOffset((place.width * .1f).roundToInt(), (place.height * .40f).roundToInt()), IntSize(wide.roundToInt(), high.roundToInt()), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            drawRect(Color(0x66060A20))
        }
        val ledge = size.height * .90f
        drawRect(Brush.verticalGradient(listOf(Color(0xFF7A4B26), Color(0xFF2A160A)), ledge - 6.dp.toPx(), size.height), Offset(0f, ledge - 6.dp.toPx()), Size(size.width, size.height))
        drawRect(Color(0x66FFD9A0), Offset(0f, ledge - 6.dp.toPx()), Size(size.width, 1.5.dp.toPx()))
        val heart = Offset(size.width / 2f, size.height * .52f)
        drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = .34f), Color.Transparent), heart, size.height * .6f), size.height * .6f, heart)
        auroraBird(art, Offset(size.width / 2f, ledge + 5.dp.toPx()), size.height * .74f, phase.value, joy.value, !motion && touches % 2 == 1)
        if (progress.level >= 5) repeat(7) { i ->
            val a = (i / 7f + phase.value) * 2 * PI.toFloat()
            star(heart + Offset(cos(a) * size.height * .42f, sin(a) * size.height * .38f), 6.dp.toPx(), Gold.copy(alpha = .55f + .4f * sin(a * 3f)))
        }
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
                    drawRect(Color(0xFF8A5A33), size = Size(size.width, size.height * .6f))
                    drawRect(Color(0xFF4A2F1B), Offset(0f, size.height * .6f), Size(size.width, size.height * .4f))
                }
                open?.takeIf { it in row }?.let { m ->
                    GestureHint((if (m in progress.medals) "Conquistada! " else if (m in progress.archivedMedals) "Conquistada em um duelo antigo. " else "Como ganhar: ") + m.description)
                }
            }
        }
    }
}
