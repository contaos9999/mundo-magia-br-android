package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.HomeHealth
import br.com.mundomagia.domain.HomeSentences

/** One step per screen. The panel owns the page and every value, so going back never loses anything. */
@Composable
internal fun GuidedPages(page: Int, total: Int, onPage: (Int) -> Unit, canGo: Boolean = true, content: @Composable () -> Unit) {
    StepTrack(page, total)
    content()
    if (page < total) Button(onClick = { onPage(page + 1) }, enabled = canGo, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Continuar") }
    if (page > 1) OutlinedButton(onClick = { onPage(page - 1) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Voltar um passo") }
}

/** Drawings of the house, shared by the room, the lamps, the scenes and the televisions. */
internal enum class HomeDrawing { LAMP, LAMP_OFF, TV, TV_OFF, NEW_LAMP, HUB, BRIDGE, TOOLS, CONTROL, SEARCH, WIFI, CERTIFICATE, LINK }

internal fun DrawScope.homeDrawing(what: HomeDrawing, p: Pen, phase: Float) {
    val span = 100f * p.unit
    val at = if (what == HomeDrawing.SEARCH) p.at((phase - .5f) * 10f, 0f) else p.center
    if (what == HomeDrawing.LAMP || what == HomeDrawing.NEW_LAMP) objectGlow(p.at(0f, -14f), span * .6f, .20f + .20f * phase)
    if (what == HomeDrawing.TV) objectGlow(p.at(0f, -6f), span * .7f, .12f + .14f * phase, Color(0xFF7DB8FF))
    objectArt(when (what) {
        HomeDrawing.LAMP -> R.drawable.obj_lamp
        HomeDrawing.LAMP_OFF -> R.drawable.obj_lamp_off
        HomeDrawing.TV -> R.drawable.obj_tv
        HomeDrawing.TV_OFF -> R.drawable.obj_tv_off
        HomeDrawing.NEW_LAMP -> R.drawable.obj_new_lamp
        HomeDrawing.HUB -> R.drawable.obj_house
        HomeDrawing.BRIDGE -> R.drawable.obj_hue
        HomeDrawing.TOOLS -> R.drawable.obj_tools
        HomeDrawing.CONTROL -> R.drawable.obj_control
        HomeDrawing.SEARCH -> R.drawable.obj_search
        HomeDrawing.WIFI -> R.drawable.obj_wifi
        HomeDrawing.CERTIFICATE -> R.drawable.obj_certificate
        HomeDrawing.LINK -> R.drawable.obj_wifi
    }, at, span, alpha = if (what == HomeDrawing.WIFI) .72f + .28f * phase else 1f)
}

/** In the pictures: the middle of the television over the fireplace and of the lamp beside the bed. */
private val tvSpot = Offset(.50f, .385f)
private val lampSpot = Offset(.183f, .45f)

/** The television of the castle: a hall with the fire burning. [on] goes from 0 to 1 and its light falls on the room. */
internal fun DrawScope.tvHall(on: Float, zoom: Float = 1f) {
    zoomArt(R.drawable.tv_hall, tvSpot, zoom)
    zoomArt(R.drawable.tv_hall_light, tvSpot, zoom, on, BlendMode.Plus)
}

/** The lamp of the bedroom, dark or lighting the wall. */
internal fun DrawScope.lampRoom(on: Float, zoom: Float = 1f) {
    zoomArt(R.drawable.bedroom_night, lampSpot, zoom)
    zoomArt(R.drawable.bedroom_lamp, lampSpot, zoom, on, BlendMode.Plus)
}

/** A whole scene for each thing of the house: never an object alone on an empty card. */
internal fun DrawScope.homeScene(what: HomeDrawing, phase: Float) {
    val close = size.width < size.height * 1.5f
    val glow = .86f + .14f * phase
    when (what) {
        HomeDrawing.TV -> tvHall(glow, if (close) 1.75f else 1.25f)
        HomeDrawing.TV_OFF -> tvHall(0f, if (close) 1.75f else 1.25f)
        HomeDrawing.LAMP -> lampRoom(glow, if (close) 2.2f else 1.3f)
        HomeDrawing.LAMP_OFF -> lampRoom(0f, if (close) 2.2f else 1.3f)
        HomeDrawing.LINK -> zoomArt(R.drawable.tv_link, Offset(.55f, .50f), if (close) 1.3f else 1f)
        HomeDrawing.SEARCH -> {
            tvHall(0f, 1.25f)
            objectArt(R.drawable.obj_glass, center + Offset((phase - .5f) * size.width * .34f, size.height * .06f), size.height * .55f)
        }
        else -> {
            backdrop(if (what in listOf(HomeDrawing.CONTROL, HomeDrawing.CERTIFICATE)) R.drawable.tv_hall else R.drawable.bedroom_night)
            homeDrawing(what, Pen(this, center, size.minDimension / 112f), phase)
        }
    }
}

/** A room of the castle in the dark, behind the object that matters. */
internal fun DrawScope.backdrop(@androidx.annotation.DrawableRes room: Int) {
    zoomArt(room, Offset(.5f, .45f), 1.1f)
    drawRect(Brush.radialGradient(listOf(Color(0x59050A1C), Color(0xCC050A1C)), center, size.width * .62f))
}

@Composable
internal fun HomePicture(what: HomeDrawing, modifier: Modifier = Modifier) {
    val phase = scenePhase(LocalMagicMotion.current && what != HomeDrawing.LAMP_OFF && what != HomeDrawing.TV_OFF, 2_600, androidx.compose.animation.core.RepeatMode.Reverse, still = .6f)
    // A size given by the caller wins over this one.
    Canvas(modifier.fillMaxWidth().height(112.dp).scenePiece()) { homeScene(what, phase.value) }
}
internal fun Modifier.scenePiece() = clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B1024)).border(1.dp, Color(0x99B89A58), RoundedCornerShape(14.dp)).clearAndSetSemantics { }

/** An hour chosen with four large buttons; the drawing of the clock follows it. */
@Composable
internal fun ClockChooser(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    val now = minuteOf(value) ?: 0
    fun move(by: Int) = onChange(HomeSentences.clock((now + by + 1440) % 1440))
    MMBRSectionCard(label) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(96.dp).clearAndSetSemantics { }) {
                val p = Pen(this, center, size.minDimension / 100f); val night = now < 360 || now >= 1080
                objectArt(if (night) R.drawable.obj_clock_night else R.drawable.obj_clock_day, center, size.minDimension)
                val ink = if (night) Color.White else Color(0xFF14243B)
                for (i in 0 until 12) { val a = Math.PI * i / 6; p.dot(ink, 36f * kotlin.math.sin(a).toFloat(), -36f * kotlin.math.cos(a).toFloat(), if (i % 3 == 0) 3f else 1.6f) }
                val h = Math.PI * 2 * (now % 720) / 720; val m = Math.PI * 2 * (now % 60) / 60
                p.line(ink, 0f, 0f, 20f * kotlin.math.sin(h).toFloat(), -20f * kotlin.math.cos(h).toFloat(), 5f); p.line(DeviceGold, 0f, 0f, 30f * kotlin.math.sin(m).toFloat(), -30f * kotlin.math.cos(m).toFloat(), 3f)
            }
            Text(HomeSentences.clock(now), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "$label: ${HomeSentences.clock(now)}" },
                style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        }
        listOf(listOf(-60 to "Uma hora antes", 60 to "Uma hora depois"), listOf(-5 to "5 minutos antes", 5 to "5 minutos depois")).forEach { pair ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                pair.forEach { (by, words) ->
                    OutlinedButton(onClick = { move(by) }, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(6.dp),
                        shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text(words, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

internal fun minuteOf(value: String): Int? {
    if (!value.matches(Regex("[0-9]{2}:[0-9]{2}"))) return null
    val (h, m) = value.split(":").map { it.toInt() }
    return (h * 60 + m).takeIf { h in 0..23 && m in 0..59 }
}

/** Traffic light with the word written: the color is never the only clue. */
@Composable
internal fun HealthLight(health: HomeHealth?) {
    val words = when (health) {
        HomeHealth.GREEN -> "Verde: está funcionando."
        HomeHealth.YELLOW -> "Amarelo: respondeu, mas está desligado ou esperando."
        HomeHealth.RED -> "Vermelho: não respondeu."
        null -> "Ainda não olhei."
    }
    val todo = when (health) {
        HomeHealth.GREEN -> "Não precisa fazer nada."
        HomeHealth.YELLOW -> "Se era para estar ligado, um adulto pode ligar o aparelho."
        HomeHealth.RED -> "Veja se o aparelho está na tomada e se o Wi-Fi funciona. Depois um adulto confere o endereço e a chave."
        null -> "Um adulto preenche os dados e toca em Olhar agora."
    }
    MMBRSectionCard(null) {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(104.dp).clearAndSetSemantics { }) {
                val light = when (health) { HomeHealth.GREEN -> Color(0xFF6FE07A); HomeHealth.YELLOW -> Color(0xFFFFCB5C); HomeHealth.RED -> Color(0xFFFF6B5E); null -> null }
                // A crystal ball that takes the colour of the answer.
                objectArt(R.drawable.obj_orb, center, size.minDimension)
                if (light != null) { val ball = center - Offset(0f, size.minDimension * .09f); objectGlow(ball, size.minDimension * .5f, .85f, light); objectGlow(ball, size.minDimension * .32f, .8f, light) }
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Text(words, style = MaterialTheme.typography.titleMedium)
                Text(todo, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
