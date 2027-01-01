package br.com.mundomagia.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.CatalogueGuides
import br.com.mundomagia.domain.SpellBook
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Drawings of the adventures, made for this app. They illustrate the text and never replace it. */
internal enum class AdventurePicture {
    LANTERN, LIGHTHOUSE, HOUSE, PAIR, BOOKS, SHELF, OPENBOOK, FEATHER, MAP, LETTER, GLASS, SIGN, SHIELD, RAIN, WANDS, HOURGLASS,
    GARDEN, ICE, CLOUD, BOAT, KEY, BOX, DOOR, BRIDGE, MOON, OWL, LINK, MEDAL, STAIRS, STAR, DOME, RUNES
}

private val Gold = Color(0xFFFFD27E)

/** Coordinates go from -50 to 50 around the centre of the picture. */
internal class Pen(val scope: DrawScope, val center: Offset, val unit: Float) {
    fun at(x: Float, y: Float) = Offset(center.x + x * unit, center.y + y * unit)
    fun line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 3f) =
        scope.drawLine(color, at(x1, y1), at(x2, y2), width * unit, StrokeCap.Round)
    fun dot(color: Color, x: Float, y: Float, radius: Float) = scope.drawCircle(color, radius * unit, at(x, y))
    fun ring(color: Color, x: Float, y: Float, radius: Float, width: Float = 3f) =
        scope.drawCircle(color, radius * unit, at(x, y), style = Stroke(width * unit))
    fun oval(color: Color, x: Float, y: Float, w: Float, h: Float) =
        scope.drawOval(color, at(x - w / 2, y - h / 2), Size(w * unit, h * unit))
    fun box(color: Color, x: Float, y: Float, w: Float, h: Float) = scope.drawRect(color, at(x, y), Size(w * unit, h * unit))
    fun arc(color: Color, x: Float, y: Float, radius: Float, from: Float, sweep: Float, width: Float = 3f) =
        scope.drawArc(color, from, sweep, false, at(x - radius, y - radius), Size(radius * 2 * unit, radius * 2 * unit),
            style = Stroke(width * unit, cap = StrokeCap.Round))
    fun shape(color: Color, vararg xy: Float) = scope.drawPath(Path().apply {
        for (i in xy.indices step 2) at(xy[i], xy[i + 1]).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        close()
    }, color)
    fun star(color: Color, x: Float, y: Float, radius: Float) = scope.star(at(x, y), radius * unit, color)
}

/** The object of each picture and, for what can be mended or opened, how it was before. */
private fun objectOf(picture: AdventurePicture): Pair<Int, Int?> = when (picture) {
    AdventurePicture.LANTERN -> R.drawable.obj_lantern to R.drawable.obj_lantern_off
    AdventurePicture.LIGHTHOUSE -> R.drawable.obj_lighthouse to null
    AdventurePicture.HOUSE -> R.drawable.obj_house to null
    AdventurePicture.PAIR -> R.drawable.obj_pair to null
    AdventurePicture.BOOKS -> R.drawable.obj_books to null
    AdventurePicture.SHELF -> R.drawable.obj_shelf to null
    AdventurePicture.OPENBOOK -> R.drawable.obj_openbook to null
    AdventurePicture.FEATHER -> R.drawable.obj_feather to null
    AdventurePicture.MAP -> R.drawable.obj_map to R.drawable.obj_map_off
    AdventurePicture.LETTER -> R.drawable.obj_letter to null
    AdventurePicture.GLASS -> R.drawable.obj_glass to null
    AdventurePicture.SIGN -> R.drawable.obj_sign to null
    AdventurePicture.SHIELD -> R.drawable.obj_shield to null
    AdventurePicture.RAIN -> R.drawable.obj_rain to R.drawable.obj_rain_off
    AdventurePicture.WANDS -> R.drawable.obj_wands to null
    AdventurePicture.HOURGLASS -> R.drawable.obj_hourglass to null
    AdventurePicture.GARDEN -> R.drawable.obj_garden to R.drawable.obj_garden_off
    AdventurePicture.ICE -> R.drawable.obj_ice to null
    AdventurePicture.CLOUD -> R.drawable.obj_cloud to null
    AdventurePicture.BOAT -> R.drawable.obj_boat to null
    AdventurePicture.KEY -> R.drawable.obj_key to null
    AdventurePicture.BOX -> R.drawable.obj_box to null
    AdventurePicture.DOOR -> R.drawable.obj_door to R.drawable.obj_door_off
    AdventurePicture.BRIDGE -> R.drawable.obj_bridge to R.drawable.obj_bridge_off
    AdventurePicture.MOON -> R.drawable.obj_moon to null
    AdventurePicture.OWL -> R.drawable.obj_owl to null
    AdventurePicture.LINK -> R.drawable.obj_link to null
    AdventurePicture.MEDAL -> R.drawable.obj_medal to R.drawable.obj_medal_off
    AdventurePicture.STAIRS -> R.drawable.obj_stairs to R.drawable.obj_stairs_off
    AdventurePicture.STAR -> R.drawable.obj_star to R.drawable.obj_star_off
    AdventurePicture.DOME -> R.drawable.obj_dome to null
    AdventurePicture.RUNES -> R.drawable.obj_rune_stone to null
}
/** What floats; the rest stands on something. */
private val floating = setOf(AdventurePicture.BOOKS, AdventurePicture.OPENBOOK, AdventurePicture.FEATHER, AdventurePicture.LETTER, AdventurePicture.GLASS, AdventurePicture.SHIELD,
    AdventurePicture.WANDS, AdventurePicture.CLOUD, AdventurePicture.BOAT, AdventurePicture.KEY, AdventurePicture.MOON, AdventurePicture.LINK, AdventurePicture.MEDAL, AdventurePicture.STAR)
private val shining = setOf(AdventurePicture.LANTERN, AdventurePicture.LIGHTHOUSE, AdventurePicture.MOON, AdventurePicture.STAR, AdventurePicture.HOUSE, AdventurePicture.DOOR, AdventurePicture.DOME)

/** [phase] is only movement. [whole] goes from broken (0) to mended (1) in the pictures that can be mended. */
internal fun DrawScope.adventurePicture(picture: AdventurePicture, center: Offset, span: Float, phase: Float = .5f, whole: Float = 1f) {
    val wave = sin(phase * 2 * PI.toFloat())
    if (picture == AdventurePicture.RUNES) { runeStones(center, span, phase); return }
    val (mended, broken) = objectOf(picture)
    val done = if (broken == null) 1f else whole.coerceIn(0f, 1f)
    val at = if (picture in floating) center + Offset(0f, wave * span * .025f) else center
    if (picture in shining) objectGlow(at, span * .62f, (.22f + .08f * wave) * done)
    // The broken one stays under the mended one while it appears, so the object never turns transparent.
    if (broken != null && done < 1f) objectArt(broken, at, span)
    objectArt(mended, at, span, alpha = done, turn = if (picture in floating) wave * 1.6f else 0f)
}

/** Six stones that light one after the other, always in the same order. */
private fun DrawScope.runeStones(center: Offset, span: Float, phase: Float) = repeat(6) { i ->
    val at = center + Offset((i % 3 - 1) * span * .31f, (i / 3 - .5f) * span * .34f)
    val lit = (phase * 5.99f).toInt() == listOf(0, 4, 2, 3, 1, 5)[i]
    objectArt(R.drawable.obj_rune_stone, at, span * .33f)
    if (lit) objectGlow(at, span * .24f, .85f)
    star(at, span * .06f, if (lit) Color(0xFFFFF1C4) else Color(0xFF9FAAC8))
}

/** The picture of the moment, large, at night, with the castle grounds around it. */
@Composable
internal fun StoryScene(picture: AdventurePicture, modifier: Modifier = Modifier, whole: Float = 1f, magic: Float = 0f) {
    val phase = scenePhase(LocalMagicMotion.current, 4_200, RepeatMode.Restart, still = .25f)
    val shape = RoundedCornerShape(18.dp)
    val aurora = if (picture == AdventurePicture.OWL) auroraArt() else null
    val grounds = castlePicture(R.drawable.hunt_clearing)
    Canvas(modifier.fillMaxWidth().height(210.dp).clip(shape).border(1.5.dp, Color(0xFFB89A58), shape).clearAndSetSemantics { }) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1636), Color(0xFF26356E), Color(0xFF1A2550))))
        if (grounds != null) coverArt(grounds)
        drawRect(Brush.radialGradient(listOf(Color(0x33050A1C), Color(0xCC050A1C)), center, size.width * .62f))
        objectShadow(Offset(center.x, size.height * .88f), size.height * .8f)
        drawCircle(Brush.radialGradient(listOf(Color(0x55FFD27E), Color.Transparent), center, size.height * .62f), size.height * .62f, center)
        if (aurora != null) auroraBird(aurora, Offset(center.x, size.height * .94f), size.height * .84f, phase.value, if (magic > 0f) magic else 1f, false)
        else adventurePicture(picture, center, size.height * .8f, phase.value, whole)
        if (magic > 0f && magic < 1f) repeat(16) { i ->
            val a = i * PI.toFloat() / 8
            star(center + Offset(cos(a), sin(a)) * (size.height * (.12f + .42f * magic)), 6.dp.toPx() * (1.2f - magic), Gold.copy(alpha = 1f - magic))
        }
    }
}

/** A small still picture for cards and places. */
@Composable
internal fun PictureTile(picture: AdventurePicture, modifier: Modifier = Modifier, moving: Boolean = false) {
    if (picture == AdventurePicture.OWL) { AuroraBird(modifier); return }
    val phase = scenePhase(moving && LocalMagicMotion.current, 4_200, still = .25f)
    Canvas(modifier.clearAndSetSemantics { }) { adventurePicture(picture, center, size.minDimension * .9f, phase.value) }
}

/** One choice: a drawing, its name and the whole card as the button. */
@Composable
internal fun PictureCard(title: String, onClick: () -> Unit, enabled: Boolean = true, note: String? = null, highlighted: Boolean = false, action: String? = null, chosen: Boolean? = null, picture: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().alpha(if (enabled) 1f else .5f).clip(shape)
        .background(Brush.verticalGradient(if (highlighted) listOf(Color(0xFF6A5420), Color(0xFF2B2A3C)) else listOf(Color(0xFF1B2F5C), Color(0xFF0A1730))))
        .border(if (highlighted) 2.dp else 1.dp, if (highlighted) Gold else Color(0xFFB89A58), shape)
        .clickable(enabled = enabled, role = if (chosen == null) Role.Button else Role.RadioButton, onClickLabel = action, onClick = onClick)
        .then(if (chosen == null) Modifier else Modifier.semantics { selected = chosen })
        .padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        picture()
        Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Gold, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun <T> PictureGrid(items: List<T>, across: Int = 2, card: @Composable (T) -> Unit) {
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 240.dp || scale >= 1.6f) 1 else if (across > 2 && (maxWidth < 300.dp || scale >= 1.2f)) 2 else across
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(columns).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { pair.forEach { Box(Modifier.weight(1f)) { card(it) } } }
            }
        }
    }
}

/** A spell is always shown with the same drawing that casts it. */
@Composable
internal fun SpellCard(id: String, enabled: Boolean = true, highlighted: Boolean = false, onClick: () -> Unit) {
    PictureCard(SpellBook.byId(id)?.name ?: id, onClick, enabled, highlighted = highlighted) {
        CatalogueGuides.entries[id]?.let { SpellGestureSymbol(it, Modifier.fillMaxWidth().height(92.dp).clearAndSetSemantics { }) }
    }
}

/** Story text for whoever reads and for whoever listens. */
@Composable
internal fun StoryText(text: String, spoken: String = text, ear: Color = Color(0xFFFFD27E)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // A child learning to read needs whole words.
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.merge(JustifiedParagraph).copy(hyphens = Hyphens.None))
        ListenButton(spoken.take(500), ear)
    }
}
