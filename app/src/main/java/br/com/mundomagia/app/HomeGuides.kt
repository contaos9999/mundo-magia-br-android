package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
internal enum class HomeDrawing { LAMP, LAMP_OFF, TV, TV_OFF, NEW_LAMP, HUB, BRIDGE, TOOLS, CONTROL, SEARCH, WIFI, CERTIFICATE }

internal fun DrawScope.homeDrawing(what: HomeDrawing, p: Pen, phase: Float) {
    val gold = Color(0xFFFFD27E); val stone = Color(0xFF8C97B8); val dark = Color(0xFF0B1636); val paper = Color(0xFFF3E3BC); val blue = Color(0xFF7DB8FF)
    fun bulb(on: Boolean) {
        if (on) { p.dot(gold.copy(alpha = .12f + .12f * phase), 0f, -8f, 44f); p.dot(gold.copy(alpha = .18f), 0f, -8f, 33f) }
        p.dot(if (on) gold else stone, 0f, -10f, 23f); p.shape(if (on) gold else stone, -15f, 6f, 15f, 6f, 10f, 20f, -10f, 20f)
        p.box(Color(0xFF4C587F), -10f, 20f, 20f, 5f); p.box(stone, -10f, 27f, 20f, 5f); p.box(Color(0xFF4C587F), -6f, 34f, 12f, 5f)
    }
    fun screen(on: Boolean) {
        p.box(Color(0xFF4C587F), -44f, -32f, 88f, 56f); p.box(if (on) Color(0xFF24407A) else dark, -39f, -27f, 78f, 46f)
        if (on) p.star(gold, 0f, -4f, 11f + 4f * phase)
        p.line(stone, 0f, 24f, 0f, 34f, 4f); p.line(stone, -18f, 36f, 18f, 36f, 4f)
    }
    when (what) {
        HomeDrawing.LAMP -> bulb(true)
        HomeDrawing.LAMP_OFF -> bulb(false)
        HomeDrawing.TV -> screen(true)
        HomeDrawing.TV_OFF -> screen(false)
        HomeDrawing.NEW_LAMP -> {
            p.shape(Color(0xFFA9713F), -36f, 2f, 36f, 2f, 30f, 42f, -30f, 42f); p.shape(Color(0xFF6E4526), -36f, 2f, -46f, -8f, -8f, -8f, 0f, 2f); p.shape(Color(0xFF6E4526), 36f, 2f, 46f, -8f, 8f, -8f, 0f, 2f)
            p.dot(gold.copy(alpha = .2f + .2f * phase), 0f, -22f, 26f); p.dot(gold, 0f, -24f, 15f); p.box(stone, -6f, -10f, 12f, 8f); p.star(paper, 0f, 22f, 9f)
        }
        HomeDrawing.HUB -> {
            p.shape(paper, -30f, 0f, 30f, 0f, 30f, 38f, -30f, 38f); p.shape(Color(0xFFD96C5F), -40f, 0f, 40f, 0f, 0f, -34f); p.box(Color(0xFFA9713F), -7f, 16f, 14f, 22f)
            p.dot(gold.copy(alpha = .5f + .5f * phase), -18f, 14f, 6f); p.dot(gold.copy(alpha = 1f - .5f * phase), 18f, 14f, 6f)
        }
        HomeDrawing.BRIDGE -> {
            p.box(paper, -20f, 8f, 40f, 30f); p.ring(blue, 0f, 23f, 7f, 3f)
            listOf(-32f, 0f, 32f).forEach { x -> p.line(stone, 0f, 8f, x, -14f, 2f); p.dot(gold.copy(alpha = .25f + .2f * phase), x, -24f, 15f); p.dot(gold, x, -24f, 9f) }
        }
        HomeDrawing.TOOLS -> { p.ring(stone, 0f, 0f, 24f, 11f); for (i in 0 until 8) { val a = Math.PI * i / 4; val x = kotlin.math.cos(a).toFloat(); val y = kotlin.math.sin(a).toFloat(); p.line(stone, x * 28f, y * 28f, x * 38f, y * 38f, 9f) }; p.dot(gold, 0f, 0f, 6f) }
        HomeDrawing.CONTROL -> { p.box(Color(0xFF4C587F), -15f, -42f, 30f, 84f); p.dot(Color(0xFFFF8A7A), 0f, -30f, 6f); for (i in 0..2) for (k in 0..1) p.dot(if (i == (phase * 2.9f).toInt()) gold else stone, -6f + k * 12f, -10f + i * 14f, 4f) }
        HomeDrawing.SEARCH -> { screen(false); p.ring(gold, 14f + 10f * phase, 2f, 17f, 5f); p.line(gold, 27f + 10f * phase, 15f, 40f + 10f * phase, 28f, 7f) }
        HomeDrawing.WIFI -> { for (i in 1..3) p.arc(if (phase * 3 >= i - 1) blue else Color(0xFF3A4A68), 0f, 24f, 14f * i, 225f, 90f, 6f); p.dot(blue, 0f, 24f, 6f) }
        HomeDrawing.CERTIFICATE -> { p.box(paper, -34f, -26f, 68f, 48f); for (i in 0..2) p.line(stone, -24f, -14f + i * 11f, 22f - i * 8f, -14f + i * 11f, 3f); p.dot(Color(0xFFD96C5F), 20f, 20f, 13f); p.star(gold, 20f, 20f, 9f) }
    }
}

@Composable
internal fun HomePicture(what: HomeDrawing, modifier: Modifier = Modifier) {
    val phase = scenePhase(LocalMagicMotion.current && what != HomeDrawing.LAMP_OFF && what != HomeDrawing.TV_OFF, 2_600, androidx.compose.animation.core.RepeatMode.Reverse, still = .6f)
    Canvas(modifier.size(92.dp).clearAndSetSemantics { }) { homeDrawing(what, Pen(this, center, size.minDimension / 100f), phase.value) }
}

/** An hour chosen with four large buttons; the drawing of the clock follows it. */
@Composable
internal fun ClockChooser(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    val now = minuteOf(value) ?: 0
    fun move(by: Int) = onChange(HomeSentences.clock((now + by + 1440) % 1440))
    MMBRSectionCard(label) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(96.dp).clearAndSetSemantics { }) {
                val p = Pen(this, center, size.minDimension / 100f); val night = now < 360 || now >= 1080
                p.dot(if (night) Color(0xFF12305A) else Color(0xFFF3E3BC), 0f, 0f, 44f); p.ring(DeviceGold, 0f, 0f, 45f, 4f)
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
            Canvas(Modifier.size(width = 60.dp, height = 132.dp)) {
                val p = Pen(this, center, size.height / 132f)
                p.box(Color(0xFF26334E), -26f, -64f, 52f, 128f)
                listOf(HomeHealth.RED to Color(0xFFFF6B5E), HomeHealth.YELLOW to Color(0xFFFFD27E), HomeHealth.GREEN to Color(0xFF6FD07A)).forEachIndexed { i, (which, color) ->
                    val y = -41f + 41f * i
                    if (which == health) { p.dot(color.copy(alpha = .3f), 0f, y, 20f); p.dot(color, 0f, y, 16f) } else p.dot(color.copy(alpha = .16f), 0f, y, 16f)
                }
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Text(words, style = MaterialTheme.typography.titleMedium)
                Text(todo, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
