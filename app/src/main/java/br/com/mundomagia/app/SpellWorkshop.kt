package br.com.mundomagia.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.drawscope.withTransform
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
    val table = castlePicture(R.drawable.workshop_table)
    val spoken = "Caldeirão mágico: " + listOfNotNull(first?.ptName(), second?.ptName(), effect?.let(::personalEffectLabel)).joinToString(", ").ifEmpty { "vazio" }
    Canvas(modifier.fillMaxWidth().height(215.dp).clip(shape).background(Color(0xFF140F2E)).border(2.dp, Color(0xFFB89A58), shape).semantics { contentDescription = spoken }) {
        if (table != null) coverArt(table)
        // In the picture: the middle of the brew and half of its width.
        val frame = pictureFrame(size, table?.let { Size(it.width.toFloat(), it.height.toFloat()) } ?: size)
        val pot = Offset(frame.left + frame.width * .5f, frame.top + frame.height * .545f)
        val r = frame.width * .105f
        val slot = size.height * .17f
        val at = listOf(Offset(size.width * .17f, size.height * .34f), Offset(size.width * .83f, size.height * .34f))
        listOf(first, second).forEachIndexed { i, gesture ->
            drawCircle(Color(0x99061229), slot, at[i])
            drawCircle(if (gesture == null) Color(0xFF8C97B8) else Gold, slot, at[i], style = Stroke(2.dp.toPx(), pathEffect = if (gesture == null) PathEffect.dashPathEffect(floatArrayOf(14f, 12f)) else null))
            if (gesture != null) {
                gestureDrawing(gesture, at[i], slot * 1.15f, Gold, 4.dp.toPx())
                val from = at[i] + Offset(0f, slot)
                val into = pot
                repeat(5) { k ->
                    val t = (phase.value + k / 5f) % 1f
                    val spark = from + (into - from) * t - Offset(0f, sin(t * PI.toFloat()) * size.height * .07f)
                    ember(spark, (4.6f - 2f * t).dp.toPx(), Glow.copy(alpha = .3f + .6f * (1f - t)))
                }
            }
        }
        brew(pot, r, phase.value, effect, shown.value)
        if (effect != null) {
            val rise = shown.value
            val heart = Offset(pot.x, pot.y - r * (.5f + 1.35f * rise))
            val span = r * (.35f + .6f * rise)
            drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = .15f + .4f * rise), Color.Transparent), heart, span * 2.2f), span * 2.2f, heart)
            personalEffectDrawing(effect, heart, span)
            if (rise > .95f) repeat(10) { i ->
                val a = (i / 10f + phase.value) * 2f * PI.toFloat()
                star(heart + Offset(cos(a), sin(a)) * span * 1.7f, 4.dp.toPx(), Gold.copy(alpha = .5f + .5f * sin(a * 3f)))
            }
        }
    }
}

/** The light and the bubbles of the potion take the colour of the magic that is about to be born. */
private fun DrawScope.brew(c: Offset, r: Float, phase: Float, effect: PersonalEffect?, rise: Float) {
    val brew = when (effect) {
        PersonalEffect.STAR -> Color(0xFFFFC24A)
        PersonalEffect.SHIELD -> Color(0xFF4E8FE0)
        PersonalEffect.FLOWER -> Color(0xFFF07FB8)
        null -> Color(0xFF6A7FC4)
    }
    withTransform({ scale(1f, .34f, c) }) { objectGlow(c, r * 1.1f, if (effect == null) .35f else .95f, brew) }
    objectGlow(c - Offset(0f, r * .5f), r * 2.2f, .18f + .30f * rise, brew)
    repeat(7) { i ->
        val t = (phase + i * .37f) % 1f
        val at = Offset(c.x + (i - 3) * r * .24f, c.y - t * r * .8f)
        objectGlow(at, (4f + 5f * t).dp.toPx(), .9f * (1f - t), brew)
        drawCircle(Color.White.copy(alpha = .55f * (1f - t)), (1.2f + 1.2f * t).dp.toPx(), at)
    }
    // The fire under the pot.
    val fire = Offset(c.x, c.y + r * 2.4f)
    objectGlow(fire, r * 1.3f, .20f + .14f * sin(phase * 10f * PI.toFloat()), Color(0xFFFF8A2E))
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
        val arm = 9.dp.toPx()
        metalRod(listOf(center - Offset(arm, 0f), center + Offset(arm, 0f)), 2.4.dp.toPx(), Gold); metalRod(listOf(center - Offset(0f, arm), center + Offset(0f, arm)), 2.4.dp.toPx(), Gold)
    },
    MagicStep("Escolha a magia que vai sair.", R.drawable.workshop_table) { phase ->
        PersonalEffect.entries.forEachIndexed { i, effect ->
            val c = Offset(size.width * (i + 1) / 4f, center.y)
            if ((phase * 2.99f).toInt() == i) objectGlow(c, size.height * .48f, .7f, Gold)
            personalEffectDrawing(effect, c, size.height * .26f)
        }
    },
    MagicStep("Desenhe e guarde no seu livro.", R.drawable.workshop_table) { phase ->
        personalEffectDrawing(PersonalEffect.STAR, center, size.height * (.18f + .16f * phase)); floatingDust(phase, 14, Gold)
    },
)
