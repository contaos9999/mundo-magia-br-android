package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.HouseDeed
import br.com.mundomagia.domain.HousePoints
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sin
import kotlinx.coroutines.CancellationException

/** The wizards of one house on this phone, or null while they are not known. */
@Composable
internal fun houseMembers(db: LocalDatabase, house: String): List<HouseMember>? {
    var members by remember(house) { mutableStateOf<List<HouseMember>?>(null) }
    LaunchedEffect(db, house) {
        try { db.dao().houseMembers(house).collect { members = it } } catch (e: CancellationException) { throw e } catch (_: Exception) { members = null }
    }
    return members
}
internal val HouseMember.points get() = HousePoints.total(facts, companion)

/** An hourglass whose stones have the colour of the house. It only draws: the numbers are always written beside it. */
@Composable
internal fun HouseHourglass(total: Int, house: String, modifier: Modifier) {
    val motion = LocalMagicMotion.current
    val phase = scenePhase(motion, 6_000, still = .35f)
    val color = houseLight(house)
    Canvas(modifier.aspectRatio(.56f).clearAndSetSemantics { }) { hourglass(HousePoints.glass(total).first, color, phase.value, total > 0) }
}

private const val STONES = 92
/** Half of the width of the glass at a height from -1 (top) to 1 (bottom). */
private fun half(y: Float): Float {
    val far = abs(y)
    return .05f + .33f * sin((far.coerceIn(0f, 1f) * .92f).let { it * it * (3 - 2 * it) } * PI.toFloat() / 2f)
}

private fun DrawScope.hourglass(full: Float, color: Color, phase: Float, flowing: Boolean) {
    val w = size.width; val h = size.height
    val top = h * .085f; val deep = h * .83f
    fun at(x: Float, y: Float) = Offset(w * (.5f + x), top + deep * (y + 1f) / 2f)
    val glass = Path().apply {
        for (i in 0..48) at(-half(i / 24f - 1f), i / 24f - 1f).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        for (i in 48 downTo 0) at(half(i / 24f - 1f), i / 24f - 1f).let { lineTo(it.x, it.y) }
        close()
    }
    drawOval(Brush.radialGradient(listOf(color.copy(alpha = .34f), Color.Transparent), Offset(w / 2, h * .66f), w * .75f), Offset(-w * .2f, h * .3f), Size(w * 1.4f, h * .7f))
    val gold = Brush.horizontalGradient(listOf(Color(0xFF6B4414), Color(0xFFF6D88A), Color(0xFFB07A26), Color(0xFF5A3710)))
    // The posts behind the glass.
    for (x in listOf(.115f, .845f)) {
        drawRoundRect(gold, Offset(w * x, h * .06f), Size(w * .04f, h * .88f), CornerRadius(w * .02f))
        for (y in listOf(.16f, .5f, .84f)) drawCircle(gold, w * .034f, Offset(w * (x + .02f), h * y))
    }
    drawPath(glass, Brush.verticalGradient(listOf(Color(0x3DBFD8FF), Color(0x1ABFD8FF), Color(0x4DBFD8FF))))
    clipPath(glass) {
        val size = w * .052f
        fun stone(x: Float, y: Float, i: Int) {
            val c = Offset(x, y); val r = size * (.9f + i % 3 * .1f)
            val gem = Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r * .86f, c.y - r * .2f); lineTo(c.x + r * .5f, c.y + r * .8f); lineTo(c.x - r * .5f, c.y + r * .8f); lineTo(c.x - r * .86f, c.y - r * .2f); close() }
            val shine = .5f + .5f * sin((phase * (1 + i % 3) + i * .29f) * 2f * PI.toFloat())
            drawPath(gem, Brush.linearGradient(listOf(Color.White, color, lerp(color, Color.Black, .5f)), c - Offset(r, r), c + Offset(r, r)))
            drawPath(gem, lerp(color, Color.Black, .55f), style = Stroke(w * .004f))
            drawCircle(Color.White.copy(alpha = .25f + .6f * shine), r * .16f, c - Offset(r * .25f, r * .4f))
        }
        /** Rows from the floor up. The pile of the bottom is what was won, the one above is what is still missing. */
        fun pile(floor: Float, ceiling: Float, amount: Int, seed: Int) {
            var left = amount; var y = floor; var row = 0
            while (left > 0 && y > ceiling) {
                val wide = half(((y - top) / deep * 2f - 1f).coerceIn(-1f, 1f)) * w * .92f
                val fit = (wide * 2f / (size * 1.72f)).toInt().coerceAtLeast(1)
                val here = minOf(fit, left)
                for (k in 0 until here) stone(w / 2 + (k - (here - 1) / 2f) * size * 1.72f + (row % 2 - .5f) * size * .3f, y + sin(k * 2.1f + row) * size * .18f, seed + row * 7 + k)
                left -= here; y -= size * 1.34f; row++
            }
        }
        val won = ceil(full * STONES).toInt()
        pile(top + deep * .95f, h * .5f, won, 1)
        pile(top + deep * .44f, top, ((1f - full) * STONES * .42f).toInt(), 40)
        if (flowing && full < 1f) repeat(3) { i -> val t = (phase * 2f + i / 3f) % 1f; stone(w / 2, h * .5f + deep * .34f * t * t, i) }
    }
    drawPath(glass, Color(0xB3E4F0FF), style = Stroke(w * .012f))
    for (s in listOf(-1f, 1f)) drawLine(Color.White.copy(alpha = .55f), at(-.24f, s * .8f), at(-.17f, s * .46f), w * .02f, StrokeCap.Round)
    for (y in listOf(.028f, .895f)) {
        drawRoundRect(gold, Offset(w * .05f, h * y), Size(w * .9f, h * .055f), CornerRadius(w * .03f))
        drawRoundRect(gold, Offset(w * .12f, h * (if (y < .5f) y + .045f else y - .022f)), Size(w * .76f, h * .034f), CornerRadius(w * .02f))
        drawLine(Color(0x99FFF3C8), Offset(w * .09f, h * (y + .010f)), Offset(w * .91f, h * (y + .010f)), h * .004f)
    }
}

/** What the common room shows first: the stones that this house already has. */
@Composable
internal fun HousePointsCard(members: List<HouseMember>, house: String, me: String?, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val mine = members.firstOrNull { it.id == me }?.points ?: 0
    val total = if (house.isEmpty()) mine else members.sumOf { it.points }
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Brush.horizontalGradient(listOf(Color(0xE60B0E26), houseColor(house).copy(alpha = .88f))))
            .border(1.5.dp, Color(0xFFE9B95A), shape).clickable(role = Role.Button, onClickLabel = "Ver os pontos", onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp).semantics(mergeDescendants = true) { }.testTag("house-points"),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        HouseHourglass(total, house, Modifier.height(132.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(if (total == 1) "1 ponto" else "$total pontos", color = CastleLight, style = MaterialTheme.typography.headlineMedium)
            Text(if (house.isEmpty()) "Escolha a sua casa no perfil e leve estes pontos para ela." else if (mine == total) "Cada conquista sua vira uma pedra." else "Você trouxe $mine.",
                color = Color(0xFFF7EBD2), style = MaterialTheme.typography.bodyLarge)
            Text("Como ganhar mais", color = Color(0xFFFFD27E), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Every way of winning, what each one gave and who brought it. */
@Composable
internal fun HousePointsPage(members: List<HouseMember>, house: String, me: String?, onClose: () -> Unit) {
    val motion = LocalMagicMotion.current
    val stop = LocalMagicEmergency.current
    val shown = if (house.isEmpty()) members.filter { it.id == me } else members
    val total = shown.sumOf { it.points }
    StoryTheater(onClose) {
        Box(Modifier.fillMaxSize().testTag("house-points-page")) {
            CastlePicture(commonRoomPicture(house), Modifier.matchParentSize(), motion) { phase -> commonRoomLife(phase, houseLight(house)) }
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(CastleNight.copy(alpha = .55f), CastleNight.copy(alpha = .78f))))
                .safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    OutlinedButton(onClose, Modifier.heightIn(min = 48.dp)) { Text("Voltar ao salão") }
                    if (stop != null) AccessibleEmergencyStop { stop(); onClose() }
                }
                CastlePage(Modifier.weight(1f), above = {
                    CastleTitle(houseOptions.firstOrNull { it.id == house }?.let { "Pontos da ${it.label}" } ?: "Seus pontos")
                    HouseHourglass(total, house, Modifier.height(250.dp))
                    CastleLine(if (total == 1) "1 ponto" else "$total pontos")
                    val (_, turned) = HousePoints.glass(total)
                    CastleLine(if (turned > 0) "A ampulheta já encheu $turned " + (if (turned == 1) "vez" else "vezes") + " e virou." else "Com ${HousePoints.GLASS} pontos a ampulheta enche e vira.")
                }) {
                    val sums = HouseDeed.entries.associateWith { way -> shown.sumOf { HousePoints.ledger(it.facts, it.companion).getValue(way) } }
                    PointsBox("Como ganhar pontos") {
                        for ((way, sum) in sums) PointsLine(way.title, way.line + ": " + way.points + if (way.points == 1) " ponto" else " pontos", sum)
                    }
                    if (shown.size > 1) PointsBox("Quem trouxe") { for (member in shown.sortedByDescending { it.points }) PointsLine(member.nickname, null, member.points) }
                    CastleLine("Só contam as pessoas deste aparelho. Ninguém perde pontos.")
                }
            }
        }
    }
}

@Composable
private fun PointsBox(title: String, lines: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().background(Color(0xE60B0E26), shape).border(1.dp, Color(0xFFE9B95A), shape).padding(14.dp), Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.fillMaxWidth(), color = CastleLight, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        lines()
    }
}

@Composable
private fun PointsLine(title: String, line: String?, points: Int) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = CastleLight, style = MaterialTheme.typography.titleMedium)
            if (line != null) Text(line, color = Color(0xFFE9DDC4), style = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Start))
        }
        Text(points.toString(), color = Color(0xFFFFD27E), style = MaterialTheme.typography.titleLarge)
    }
}
