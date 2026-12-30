package br.com.mundomagia.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private val Gold = Color(0xFFE2C17F)
private val GoldLine = Color(0xFFB89A58)
private val Night = Color(0xFF071426)

internal const val CREATOR_NAME = "Edivan Santos Celestino"
internal const val PROJECT_YEAR = "2026" // First commit of the repository.

internal val creatorStory = listOf(
    "O Mundo Magia BR nasceu de uma história de amor entre pai e filha.",
    "Com a descontinuação do aplicativo oficial da Magic Caster Wand, uma varinha que proporcionava tantos momentos de alegria e fantasia à minha filha Emily acabou perdendo sua funcionalidade.",
    "Ao perceber sua tristeza, decidi unir meus conhecimentos em tecnologia à minha paixão pela inovação para devolver vida à sua varinha e preservar a magia da sua infância.",
    "O que começou como um projeto pessoal tornou-se uma missão: proporcionar a outras crianças, famílias e apaixonados pelo universo da magia a oportunidade de continuar vivendo essa experiência.",
    "Mais do que um aplicativo, o Mundo Magia BR representa a união entre tecnologia, criatividade, imaginação e amor de pai.",
    "Dedico este projeto à minha filha Emily, minha maior inspiração e a verdadeira razão de tudo isso.",
)

/** Number and commit of the source on GitHub that generated this app. */
internal fun versionLabel(name: String = BuildConfig.VERSION_NAME, commit: String = BuildConfig.SOURCE_COMMIT): String =
    if (commit.isEmpty()) "Versão $name" else "Versão $name · código ${commit.take(7)} no GitHub"

/** Static, offline "About" page. No permission, network or stored data. */
@Composable
internal fun AboutCreatorScreen(motion: Boolean) {
    var shown by remember { mutableStateOf(!motion) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(700)) + slideInVertically(tween(700)) { it / 12 },
    ) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Portrait(motion)
            Text(
                CREATOR_NAME,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                color = Gold,
                textAlign = TextAlign.Center,
            )
            Text("Idealizador e criador do Mundo Magia BR", textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium)
            Text("Advogado, Analista de Sistemas e apaixonado por tecnologia.", textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            GoldCard {
                Text("Como nasceu o Mundo Magia BR", Modifier.fillMaxWidth().semantics { heading() }, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge, color = Gold)
                val voice = LocalMagicVoice.current
                // The reading turns its own page only when a paragraph was heard to the end.
                var reading by remember { mutableIntStateOf(-1) }
                fun read(index: Int) {
                    if (voice == null || index !in creatorStory.indices || !voice.available()) { reading = -1; return }
                    reading = index
                    voice.speak(creatorStory[index]) { read(index + 1) }
                }
                // An emergency stop or a missing voice also ends the reading.
                val heard = if (voice?.speaking() == true) reading else -1
                if (voice?.available() == true) OutlinedButton(
                    onClick = { if (heard >= 0) { reading = -1; voice.stop() } else read(0) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(if (heard >= 0) "Parar a história" else "Ouvir a história") }
                creatorStory.forEachIndexed { i, text ->
                    Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge,
                        color = if (i == heard) Gold else Color.Unspecified)
                }
            }
            Text(
                "“Porque a verdadeira magia nasce do amor.”",
                Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.headlineSmall,
                fontStyle = FontStyle.Italic,
                color = Gold,
                textAlign = TextAlign.Center,
            )
            HorizontalDivider(color = GoldLine.copy(alpha = .5f))
            listOf(
                "Mundo Magia BR",
                "Idealização e desenvolvimento: $CREATOR_NAME",
                versionLabel(),
                "Criado em $PROJECT_YEAR",
                "Projeto independente, sem afiliação oficial com os fabricantes da Magic Caster Wand.",
            ).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun GoldCard(content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Night,
        border = BorderStroke(1.dp, GoldLine),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun Portrait(motion: Boolean) {
    Box(
        Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize().background(
                Brush.radialGradient(listOf(Gold.copy(alpha = .35f), Color.Transparent))
            )
        )
        Image(
            painter = painterResource(R.drawable.about_creator),
            contentDescription = "Fotografia de $CREATOR_NAME",
            contentScale = ContentScale.Crop,
            modifier = Modifier.padding(20.dp).matchParentSize()
                .border(3.dp, Gold, RoundedCornerShape(24.dp))
                .padding(7.dp)
                .border(1.dp, GoldLine, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp)),
        )
        if (motion) MovingSparks() else Sparks(0f)
    }
}

@Composable
private fun MovingSparks() {
    val phase by rememberInfiniteTransition(label = "sparks").animateFloat(
        0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "phase",
    )
    Sparks(phase)
}

@Composable
private fun Sparks(phase: Float) {
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
        repeat(22) { i ->
            val x = (i * 0.618034f) % 1f
            // Keep the sparks on the frame margin so they never cross the face.
            val edge = if (i % 2 == 0) x * .07f else 1f - x * .07f
            val y = ((i * 0.381966f) + 1f - phase) % 1f
            val alpha = .25f + .55f * (1f - kotlin.math.abs(y - .5f) * 2f)
            drawCircle(Gold.copy(alpha = alpha), (1.2f + i % 3).dp.toPx(), Offset(edge * size.width, y * size.height))
        }
    }
}
