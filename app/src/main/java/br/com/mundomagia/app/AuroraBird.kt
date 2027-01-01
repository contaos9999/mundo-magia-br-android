package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** In the rendered frame, where her feet are and how tall she is. The sides are only for the open wings. */
private const val FEET = .917f
private const val TALL = .74f

internal class AuroraArt(val sitting: ImageBitmap?, val blinking: ImageBitmap?, val flying: ImageBitmap?, val worn: List<ImageBitmap>)

/** What she wears tells the level: scarf, compass, glasses and crown. */
@Composable
internal fun auroraArt(level: Int = 1): AuroraArt {
    val worn = listOf(2 to R.drawable.aurora_scarf, 3 to R.drawable.aurora_compass, 4 to R.drawable.aurora_glasses, 6 to R.drawable.aurora_crown)
    return AuroraArt(castlePicture(R.drawable.aurora_sitting), castlePicture(R.drawable.aurora_blinking), castlePicture(R.drawable.aurora_flying),
        worn.filter { level >= it.first }.mapNotNull { castlePicture(it.second) })
}

/** [joy] goes from 0 to 1 during a hop with open wings. [feet] is where she stands and [tall] her height. */
internal fun DrawScope.auroraBird(art: AuroraArt, feet: Offset, tall: Float, phase: Float, joy: Float, happy: Boolean) {
    val sitting = art.sitting ?: return
    val hop = if (joy < 1f) sin(joy * PI.toFloat()) else 0f
    val closed = phase % .5f in .44f.. .47f
    // While she hops the wings beat: open, closed, open.
    val open = happy || joy < 1f && cos(joy * 8f * PI.toFloat()) > -.35f
    val body = (if (open) art.flying else if (closed) art.blinking else null) ?: sitting
    val height = tall / TALL
    val width = height * body.width / body.height
    val shade = tall * (.34f - .10f * hop)
    drawOval(Brush.radialGradient(listOf(Color(0x99000000), Color.Transparent), feet, shade), Offset(feet.x - shade, feet.y - shade * .16f), Size(shade * 2, shade * .32f))
    val corner = Offset(feet.x - width / 2, feet.y - height * FEET - hop * tall * .22f)
    val breath = 1f + .010f * sin(phase * 4f * PI.toFloat())
    scale(1f, breath, feet) {
        for (layer in listOf(body) + art.worn) drawImage(layer, dstOffset = IntOffset(corner.x.roundToInt(), corner.y.roundToInt()), dstSize = IntSize(width.roundToInt(), height.roundToInt()), filterQuality = FilterQuality.Medium)
    }
}

/** Aurora anywhere in the castle. */
@Composable
internal fun AuroraBird(modifier: Modifier, level: Int = 1) {
    val motion = LocalMagicMotion.current
    val art = auroraArt(level)
    val phase = scenePhase(motion, 7_000, still = .2f)
    Canvas(modifier.clearAndSetSemantics { }) { auroraBird(art, Offset(size.width / 2, size.height * .97f), size.height * .95f, phase.value, 1f, false) }
}
