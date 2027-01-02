package br.com.mundomagia.app

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** The objects of the castle, modelled in 3D for this app. They are read away from the screen thread;
 * whoever draws one before it is ready draws nothing and is drawn again when it arrives. */
internal object ObjectArt : ComponentCallbacks2 {
    private const val ROOM = 48 * 1024 * 1024
    private val ready = object : LruCache<Int, ImageBitmap>(ROOM) {
        override fun sizeOf(key: Int, value: ImageBitmap) = value.width * value.height * 4
    }
    private val asked = HashSet<Int>()
    private val failures = HashMap<Int, Int>()
    private val reader = Executors.newSingleThreadExecutor { work -> Thread(work, "object-art").apply { isDaemon = true } }
    private var arrivals by mutableIntStateOf(0)
    @Volatile private var resources: Resources? = null

    fun start(context: Context) {
        resources = context.resources
        context.registerComponentCallbacks(this)
    }

    fun picture(@DrawableRes id: Int): ImageBitmap? {
        // Reading the count is what brings the drawing back when a picture arrives.
        val seen = arrivals
        ready.get(id)?.let { return it }
        val source = resources
        if (seen >= 0 && source != null && synchronized(asked) { asked.add(id) }) reader.execute {
            val picture = runCatching { BitmapFactory.decodeResource(source, id, BitmapFactory.Options().apply { inScaled = false })?.asImageBitmap() }.getOrNull()
            if (picture != null) {
                picture.prepareToDraw(); ready.put(id, picture)
                synchronized(asked) { asked.remove(id) }
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { arrivals++ }
            } else synchronized(asked) {
                // Memory may have been short for a moment: the next drawing asks again, but not forever.
                val times = (failures[id] ?: 0) + 1
                failures[id] = times
                if (times < 3) asked.remove(id)
            }
        }
        return null
    }

    override fun onTrimMemory(level: Int) { if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) ready.evictAll() }
    override fun onConfigurationChanged(newConfig: Configuration) = Unit
    @Deprecated("Android calls onTrimMemory") override fun onLowMemory() = ready.evictAll()
}

/** The frame of every object is a square; the object fills about two thirds of it. */
internal const val OBJECT_FRAME = 1.32f

/** One object with [span] of height, more or less. [turn] is in degrees. */
internal fun DrawScope.objectArt(
    @DrawableRes id: Int, center: Offset, span: Float, alpha: Float = 1f, turn: Float = 0f, mirrored: Boolean = false, filter: ColorFilter? = null,
) {
    if (alpha <= 0f) return
    val picture = ObjectArt.picture(id) ?: return
    val side = span * OBJECT_FRAME
    withTransform({
        if (turn != 0f) rotate(turn, center)
        if (mirrored) scale(-1f, 1f, center)
    }) {
        drawImage(picture, dstOffset = IntOffset((center.x - side / 2).roundToInt(), (center.y - side / 2).roundToInt()), dstSize = IntSize(side.roundToInt(), side.roundToInt()),
            alpha = alpha.coerceAtMost(1f), colorFilter = filter, filterQuality = FilterQuality.Medium)
    }
}

/** Light around an object, as if it came from it. */
internal fun DrawScope.objectGlow(center: Offset, radius: Float, strength: Float, color: Color = Color(0xFFFFC766)) {
    if (strength <= 0f || radius <= 0f) return
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = strength.coerceAtMost(1f)), Color.Transparent), center, radius), radius, center, blendMode = BlendMode.Screen)
}

/** A piece of a picture over the whole area: [focus] is the point, from 0 to 1, that should be in the middle. */
internal fun DrawScope.zoomArt(@DrawableRes id: Int, focus: Offset, zoom: Float, alpha: Float = 1f, blend: BlendMode = BlendMode.SrcOver) {
    if (alpha <= 0f) return
    val picture = ObjectArt.picture(id) ?: return
    val scale = maxOf(size.width / picture.width, size.height / picture.height) * zoom
    val wide = picture.width * scale; val tall = picture.height * scale
    val left = (size.width / 2f - wide * focus.x).coerceIn(size.width - wide, 0f); val top = (size.height / 2f - tall * focus.y).coerceIn(size.height - tall, 0f)
    clipRect {
        drawImage(picture, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()), dstSize = IntSize(wide.roundToInt(), tall.roundToInt()),
            alpha = alpha.coerceAtMost(1f), blendMode = blend, filterQuality = FilterQuality.Medium)
    }
}

/** The soft shadow that puts an object on the ground. */
internal fun DrawScope.objectShadow(center: Offset, width: Float) {
    if (width <= 0f) return
    withTransform({ scale(1f, .2f, center) }) { drawCircle(Brush.radialGradient(listOf(Color(0x99000000), Color.Transparent), center, width / 2), width / 2, center) }
}

/** A whole picture over the whole area, cut at the sides or at the top. */
internal fun DrawScope.coverArt(picture: ImageBitmap, alpha: Float = 1f, blend: BlendMode = BlendMode.SrcOver) {
    val frame = pictureFrame(size, Size(picture.width.toFloat(), picture.height.toFloat()))
    drawImage(picture, dstOffset = IntOffset(frame.left.roundToInt(), frame.top.roundToInt()), dstSize = IntSize(frame.width.roundToInt(), frame.height.roundToInt()),
        alpha = alpha.coerceIn(0f, 1f), blendMode = blend, filterQuality = FilterQuality.Medium)
}
