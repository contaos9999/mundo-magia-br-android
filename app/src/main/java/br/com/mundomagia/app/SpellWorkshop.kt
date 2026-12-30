package br.com.mundomagia.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Gold = Color(0xFFFFD27E)
private val Glow = Color(0xFF7DB8FF)

/**
 * The workshop table. Two movements fall into the cauldron and the spell is born: [born] goes from 0
 * (just the mixture) to 1 (the spell above the cauldron) as the child draws.
 */
@Composable
internal fun SpellWorkbench(first: LabGesture?, second: LabGesture?, effect: PersonalEffect?, born: Float, modifier: Modifier = Modifier) {
    val motion = LocalMagicMotion.current
    val phase = scenePhase(motion, 3_600, still = .3f)
    val shown = remember { Animatable(born) }
    LaunchedEffect(born, motion) { if (motion) shown.animateTo(born, tween(900)) else shown.snapTo(born) }
    val shape = RoundedCornerShape(20.dp)
    val spoken = "Caldeirão mágico: " + listOfNotNull(first?.ptName(), second?.ptName(), effect?.let(::personalEffectLabel)).joinToString(", ").ifEmpty { "vazio" }
    Canvas(modifier.fillMaxWidth().height(215.dp).clip(shape).border(2.dp, Color(0xFFB89A58), shape).semantics { contentDescription = spoken }) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF1A1440), Color(0xFF2B2358), Color(0xFF140F2E))))
        val pot = Offset(size.width / 2f, size.height * .72f)
        val r = size.height * .2f
        drawCircle(Brush.radialGradient(listOf(Glow.copy(alpha = .25f + .35f * shown.value), Color.Transparent), pot, r * 3f), r * 3f, pot)
        val slot = size.height * .17f
        val at = listOf(Offset(size.width * .17f, size.height * .3f), Offset(size.width * .83f, size.height * .3f))
        listOf(first, second).forEachIndexed { i, gesture ->
            drawCircle(Color(0x99061229), slot, at[i])
            drawCircle(if (gesture == null) Color(0xFF8C97B8) else Gold, slot, at[i], style = Stroke(2.dp.toPx(), pathEffect = if (gesture == null) PathEffect.dashPathEffect(floatArrayOf(14f, 12f)) else null))
            if (gesture != null) {
                gestureDrawing(gesture, at[i], slot * 1.15f, Gold, 4.dp.toPx())
                val from = at[i] + Offset(0f, slot)
                val into = pot - Offset(0f, r * .8f)
                repeat(5) { k ->
                    val t = (phase.value + k / 5f) % 1f
                    val spark = from + (into - from) * t - Offset(0f, sin(t * PI.toFloat()) * size.height * .07f)
                    drawCircle(Glow.copy(alpha = .25f + .6f * (1f - t)), (3.6f - 2f * t).dp.toPx(), spark)
                }
            }
        }
        cauldron(pot, r, phase.value, effect)
        if (effect != null) {
            val rise = shown.value
            val heart = Offset(pot.x, pot.y - r * (1.1f + 1.15f * rise))
            val span = r * (.35f + .5f * rise)
            drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = .15f + .4f * rise), Color.Transparent), heart, span * 2.2f), span * 2.2f, heart)
            personalEffectDrawing(effect, heart, span)
            if (rise > .95f) repeat(10) { i ->
                val a = (i / 10f + phase.value) * 2f * PI.toFloat()
                star(heart + Offset(cos(a), sin(a)) * span * 1.7f, 4.dp.toPx(), Gold.copy(alpha = .5f + .5f * sin(a * 3f)))
            }
        }
    }
}

private fun DrawScope.cauldron(c: Offset, r: Float, phase: Float, effect: PersonalEffect?) {
    val brew = when (effect) {
        PersonalEffect.STAR -> Color(0xFFE9B949)
        PersonalEffect.SHIELD -> Color(0xFF4E8FE0)
        PersonalEffect.FLOWER -> Color(0xFFE58AB8)
        null -> Color(0xFF6A7FC4)
    }
    repeat(3) { i ->
        val flame = r * (.35f + .12f * sin((phase + i / 3f) * 4f * PI.toFloat()))
        drawCircle(Color(0xCCF08A35), flame, Offset(c.x + (i - 1) * r * .5f, c.y + r * 1.08f)); drawCircle(Color(0xFFFFD27E), flame * .5f, Offset(c.x + (i - 1) * r * .5f, c.y + r * 1.12f))
    }
    drawArc(Color(0xFF242A3E), 0f, 180f, true, Offset(c.x - r * 1.15f, c.y - r * 1.35f), Size(r * 2.3f, r * 2.5f))
    drawArc(Color(0x33FFFFFF), 95f, 60f, false, Offset(c.x - r, c.y - r * 1.2f), Size(r * 2f, r * 2.2f), style = Stroke(3.dp.toPx()))
    drawOval(Color(0xFF3A4360), Offset(c.x - r * 1.3f, c.y - r * .42f), Size(r * 2.6f, r * .7f))
    drawOval(brew, Offset(c.x - r * 1.1f, c.y - r * .3f), Size(r * 2.2f, r * .46f))
    repeat(5) { i ->
        val t = (phase + i * .37f) % 1f
        drawCircle(brew.copy(alpha = .8f * (1f - t)), (2f + 4f * t).dp.toPx(), Offset(c.x + (i - 2) * r * .36f, c.y - r * .1f - t * r * .7f), style = Stroke(1.5.dp.toPx()))
    }
}

/** An effect as a picture to choose. */
@Composable
internal fun PersonalEffectPicture(effect: PersonalEffect, modifier: Modifier) {
    Canvas(modifier.clearAndSetSemantics { }) { personalEffectDrawing(effect, center, size.minDimension * .36f) }
}

/** Two movements and what they do together. */
@Composable
internal fun PersonalSpellPicture(spell: PersonalSpell) {
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
        SpellGestureSymbol(listOf(spell.first, spell.second), Modifier.weight(1.7f).height(78.dp), motion = false)
        PersonalEffectPicture(spell.effect, Modifier.weight(1f).height(78.dp))
    }
}

/** Why a pair of movements or a name cannot be used. The store still applies the complete rule. */
internal fun pairProblem(first: LabGesture?, second: LabGesture?, own: String?, rows: List<PersonalSpell>): String? =
    if (first == null || second == null) null
    else if (first == second) "Escolha dois movimentos diferentes."
    else if (rows.any { it.id != own && it.first == first && it.second == second })
        "Essa dupla já é de outro feitiço. Troque um movimento."
    else null

internal fun nameProblem(raw: String, own: String?, rows: List<PersonalSpell>): String? {
    val name = raw.trim()
    return if (name.isEmpty()) null
    else if (PersonalSpellRules.normalized(name) == null) "Use só letras, de 3 a 40."
    else if (SpellBook.entries.any { PersonalSpellRules.conflicts(name, it.name) } || Catalogue62Migration.retiredNames.any { PersonalSpellRules.conflicts(name, it) } ||
        rows.any { it.id != own && PersonalSpellRules.conflicts(name, it.name) }) "Já existe um feitiço com nome parecido. Invente outro."
    else null
}

internal val workshopSteps = listOf(
    MagicStep("Junte dois movimentos.") { phase ->
        val a = Offset(size.width * .3f, center.y); val b = Offset(size.width * .7f, center.y)
        gestureDrawing(LabGesture.CIRCLE, a, size.height * .5f, if (phase < .5f) Gold else Gold.copy(alpha = .5f), 5.dp.toPx())
        gestureDrawing(LabGesture.ZIGZAG, b, size.height * .5f, if (phase >= .5f) Gold else Gold.copy(alpha = .5f), 5.dp.toPx())
        drawLine(Color.White, center - Offset(9.dp.toPx(), 0f), center + Offset(9.dp.toPx(), 0f), 4.dp.toPx()); drawLine(Color.White, center - Offset(0f, 9.dp.toPx()), center + Offset(0f, 9.dp.toPx()), 4.dp.toPx())
    },
    MagicStep("Escolha a magia que vai sair.") { phase ->
        PersonalEffect.entries.forEachIndexed { i, effect ->
            val c = Offset(size.width * (i + 1) / 4f, center.y)
            if ((phase * 2.99f).toInt() == i) drawCircle(Gold.copy(alpha = .22f), size.height * .4f, c)
            personalEffectDrawing(effect, c, size.height * .26f)
        }
    },
    MagicStep("Desenhe e chame um adulto para guardar.") { phase ->
        personalEffectDrawing(PersonalEffect.STAR, center, size.height * (.18f + .16f * phase)); floatingDust(phase, 14, Gold)
    },
)
