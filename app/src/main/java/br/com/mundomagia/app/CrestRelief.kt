package br.com.mundomagia.app

import android.content.res.Resources
import android.graphics.Bitmap
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Turns the flat drawing of a crest into a piece of enamel and metal: the animal swells between lines of wire, a
 * golden frame follows the outline, and a warm and a cold light fall on it. The drawing is only read, never changed.
 */
internal object CrestRelief {
    const val SIDE = 400
    private const val DRAWING = 348
    private const val TOP = 20
    private const val THICKNESS = 12
    private val pieces = LruCache<Int, Bitmap>(4)
    fun ready(id: Int): Bitmap? = pieces.get(id)

    suspend fun sculpt(resources: Resources, @DrawableRes id: Int): Bitmap? = ready(id) ?: withContext(Dispatchers.Default) {
        try {
            val drawing = ResourcesCompat.getDrawable(resources, id, null) ?: return@withContext null
            val wide = drawing.intrinsicWidth.coerceAtLeast(1); val tall = drawing.intrinsicHeight.coerceAtLeast(1)
            val scale = DRAWING / max(wide, tall).toFloat()
            val w = (wide * scale).toInt().coerceAtLeast(1); val h = (tall * scale).toInt().coerceAtLeast(1)
            val flat = createBitmap(SIDE, SIDE)
            drawing.setBounds((SIDE - w) / 2, TOP + (DRAWING - h) / 2, (SIDE + w) / 2, TOP + (DRAWING + h) / 2)
            drawing.draw(android.graphics.Canvas(flat))
            val pixels = IntArray(SIDE * SIDE); flat.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE); flat.recycle()
            Bitmap.createBitmap(sculpt(pixels, SIDE) ?: return@withContext null, SIDE, SIDE, Bitmap.Config.ARGB_8888).also { pieces.put(id, it) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** The colours of a square drawing in, the lit piece out. Null when there is nothing drawn. */
    fun sculpt(pixels: IntArray, side: Int): IntArray? {
        val count = side * side
        val alpha = FloatArray(count) { (pixels[it] ushr 24) / 255f }
        val inside = alpha.count { it > .5f }
        if (inside < count / 50) return null
        fun part(i: Int, shift: Int) = (pixels[i] shr shift and 255) / 255f
        val edge = depth(side) { alpha[it] > .5f }; val rim = side * .042f

        // The colour that covers most of the shield is the enamel; what differs from it are the lines of the drawing.
        fun median(shift: Int): Float {
            val many = IntArray(256); var total = 0
            for (i in 0 until count) if (edge[i] > rim) { many[pixels[i] shr shift and 255]++; total++ }
            var seen = 0; for (v in 0..255) { seen += many[v]; if (seen * 2 >= total) return v / 255f }
            return 0f
        }
        val enamel = floatArrayOf(median(16), median(8), median(0))
        val pale = enamel[0] * .3f + enamel[1] * .59f + enamel[2] * .11f > .6f
        val line = FloatArray(count) {
            if (edge[it] < rim) 0f else ((abs(part(it, 16) - enamel[0]) + abs(part(it, 8) - enamel[1]) + abs(part(it, 0) - enamel[2]) - .25f) / .35f).coerceIn(0f, 1f)
        }

        // Between the lines the enamel swells like a cushion, and that gives the animal its body. The lines are wires of metal.
        val open = depth(side) { edge[it] >= rim && line[it] <= .5f }
        val wire = depth(side) { line[it] > .5f }
        val cushion = blur(FloatArray(count) { val t = 1 - (open[it] / (side * .085f)).coerceIn(0f, 1f); sqrt(1 - t * t) * 15f * (1 - line[it]) }, side, 1.6f)
        val height = blur(FloatArray(count) {
            val d = edge[it]
            if (d < rim) { val t = 2 * d / rim - 1; sqrt(max(0f, 1 - t * t)) * 14f + 4f }
            else cushion[it] + 3f * line[it] + if (line[it] > .3f) sqrt(min(wire[it], 5f) / 5f) * 9f else 0f
        }, side, 1.1f)
        val around = blur(height, side, 7f)

        val out = IntArray(count)
        val shadow = blur(alpha, side, 8f)
        for (y in 0 until side) for (x in 0 until side) {
            val i = y * side + x
            // Under the piece: its shadow on the wall, then its golden side.
            var r = 0f; var g = 0f; var b = 0f
            var a = if (y >= 14 && x >= 5) shadow[i - 14 * side - 5] * .6f else 0f
            for (step in THICKNESS downTo 1) if (y >= step) {
                val cover = alpha[i - step * side]
                if (cover > 0f) { val light = .58f - .33f * step / THICKNESS; r += (GOLD[0] * light - r) * cover; g += (GOLD[1] * light - g) * cover; b += (GOLD[2] * light - b) * cover; a += (1 - a) * cover }
            }
            val cover = alpha[i]
            if (cover > 0f) {
                val gx = (height[if (x + 1 < side) i + 1 else i] - height[if (x > 0) i - 1 else i]) / 2
                val gy = (height[if (y + 1 < side) i + side else i] - height[if (y > 0) i - side else i]) / 2
                val nz = 1 / sqrt(gx * gx + gy * gy + 1); val nx = -gx * nz; val ny = -gy * nz
                fun faces(light: FloatArray) = max(0f, nx * light[0] + ny * light[1] + nz * light[2])
                val warm = faces(WARM); val cold = faces(COLD)
                val metal = if (edge[i] < rim) 1f else line[i]
                val shine = faces(SHINE).pow(38) * (.3f + .35f * metal)
                val back = faces(BACK).pow(30) * .2f
                val hollow = (1 - (around[i] - height[i]) * .065f).coerceIn(.4f, 1.12f)
                fun lit(channel: Int): Float {
                    val drawn = part(i, 16 - 8 * channel)
                    val own = if (edge[i] < rim) GOLD[channel] else {
                        // On a pale shield the lines keep their dark enamel; on the others they are gilded.
                        val thread = if (pale) drawn * .9f + .03f else GOLD[channel] * .69f + drawn * .45f
                        drawn.pow(1.25f) * .92f * (1 - line[i]) + thread * line[i]
                    }
                    return (own * (.3f + .95f * warm * SUN[channel] + .25f * cold * MOON[channel]) * hollow + shine * GLINT[channel] + back * MOONGLINT[channel]).coerceIn(0f, 1f)
                }
                r += (lit(0) - r) * cover; g += (lit(1) - g) * cover; b += (lit(2) - b) * cover; a += (1 - a) * cover
            }
            fun byte(v: Float) = (v * 255 + .5f).toInt().coerceIn(0, 255)
            out[i] = byte(a) shl 24 or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
        }
        return out
    }

    private fun unit(x: Float, y: Float, z: Float) = sqrt(x * x + y * y + z * z).let { floatArrayOf(x / it, y / it, z / it) }
    private val WARM = unit(-.55f, -.7f, .75f)
    private val COLD = unit(.8f, .3f, .5f)
    private val SHINE = unit(-.3f, -.38f, 1f)
    private val BACK = unit(.42f, .2f, 1f)
    private val GOLD = floatArrayOf(.80f, .52f, .18f)
    private val SUN = floatArrayOf(1.08f, 1f, .88f)
    private val MOON = floatArrayOf(.6f, .75f, 1.2f)
    private val GLINT = floatArrayOf(1f, .93f, .75f)
    private val MOONGLINT = floatArrayOf(.45f, .6f, 1f)

    private fun blur(source: FloatArray, side: Int, spread: Float): FloatArray {
        val reach = (spread * 3).toInt().coerceAtLeast(1)
        val weight = FloatArray(2 * reach + 1) { val d = (it - reach) / spread; exp(-d * d / 2) }
        val total = weight.sum(); for (i in weight.indices) weight[i] /= total
        fun pass(from: FloatArray, step: Int, line: Int) = FloatArray(from.size).also { to ->
            for (l in 0 until side) for (p in 0 until side) {
                var sum = 0f
                for (w in weight.indices) sum += weight[w] * from[l * line + (p + w - reach).coerceIn(0, side - 1) * step]
                to[l * line + p * step] = sum
            }
        }
        return pass(pass(source, 1, side), side, 1)
    }

    /** How far each point is from the outline, exact, in two passes of parabolas. The border of the image is outside too. */
    private fun depth(side: Int, filled: (Int) -> Boolean): FloatArray {
        val square = FloatArray(side * side) { if (filled(it)) FAR else 0f }
        fun pass(step: Int, line: Int) {
            val value = FloatArray(side + 2); val at = IntArray(side + 2); val from = FloatArray(side + 3)
            for (l in 0 until side) {
                for (p in 0 until side) value[p + 1] = square[l * line + p * step]
                value[0] = 0f; value[side + 1] = 0f
                var k = 0; at[0] = 0; from[0] = -FAR; from[1] = FAR
                for (q in 1..side + 1) {
                    var s: Float
                    while (true) { val v = at[k]; s = (value[q] + q * q - (value[v] + v * v)) / (2f * (q - v)); if (s <= from[k] && k > 0) k-- else break }
                    k++; at[k] = q; from[k] = s; from[k + 1] = FAR
                }
                k = 0
                for (p in 1..side) { while (from[k + 1] < p) k++; val d = p - at[k]; square[l * line + (p - 1) * step] = min(FAR, d * d + value[at[k]]) }
            }
        }
        pass(1, side); pass(side, 1)
        return FloatArray(side * side) { sqrt(square[it]) }
    }
    private const val FAR = 1_000_000f
}

/** The crest as a lit piece; the plain drawing stands in for the moment it takes to sculpt it. */
@Composable
internal fun sculptedCrest(@DrawableRes id: Int): Painter {
    val resources = LocalResources.current
    var piece by remember(id) { mutableStateOf(CrestRelief.ready(id)) }
    LaunchedEffect(resources, id) { if (piece == null) piece = CrestRelief.sculpt(resources, id) }
    return piece?.let { remember(it) { BitmapPainter(it.asImageBitmap()) } } ?: painterResource(id)
}
