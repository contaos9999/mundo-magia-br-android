package br.com.mundomagia.app


import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.mundomagia.domain.PatronusAnimal
import java.io.IOException
import java.text.Normalizer
import java.util.Locale

@Composable
internal fun RestorationSpellArtwork(
    spellName: String,
    steps: List<br.com.mundomagia.domain.LabGesture>,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
) {
    val slug = spellSlug(spellName)

    val titleFont = restorationTitleFont()
    val backgrounds = spellBackgrounds(slug)
    val hasArtwork = backgrounds.isNotEmpty()

    val shape = RoundedCornerShape(8.dp)
    val action = if (onOpen == null) Modifier else Modifier.clickable(role=Role.Button,onClickLabel="Abrir $spellName",onClick=onOpen)

    Surface(
        modifier = modifier
            .aspectRatio(4f / 5f)
            .clip(shape)
            .then(action),
        shape = shape,
        color = Color(0xFF071B4E),
    ) {
        Box(Modifier.fillMaxSize()) {

            if (hasArtwork) {
                backgrounds.forEach { layer ->
                    Image(
                        painter = layer,
                        contentDescription = null,
                        modifier = Modifier
                            .matchParentSize()
                            .scale(1.1f),
                        contentScale = ContentScale.Crop,
                    )
                }
            } else {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0xFF223A7A),
                                .55f to Color(0xFF10285E),
                                1f to Color(0xFF04132C),
                            )
                        )
                )
            }

            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        .48f to Color.Transparent,
                        .74f to Color(0x99010E1F),
                        1f to Color(0xE6010E1F),
                    )
                )
            )

            // Same movement the recognizer expects. Ready-made figures here once disagreed with it.
            SpellGestureSymbol(steps, Modifier.align(Alignment.BottomCenter).padding(bottom = if (onOpen == null) 10.dp else 46.dp).fillMaxWidth(.9f).height(72.dp), motion = false)

            if (onOpen != null) {
                Text(
                    text = spellName,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 15.dp, vertical = 15.dp),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    fontFamily = titleFont,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

internal fun spellSlug(spellName: String): String = Normalizer.normalize(spellName, Normalizer.Form.NFD).filterNot { character ->
    val type = Character.getType(character)
    type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() || type == Character.ENCLOSING_MARK.toInt()
}.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')

/** The app's own scene of the spell: a wizard casting it and its effect happening. */
internal fun ownSpellScene(slug: String) = "spell_scenes/$slug.webp"

/** The animal chosen by the active profile. It is the only thing that changes the picture of a spell. */
internal val LocalPatronus = compositionLocalOf<PatronusAnimal?> { null }

/** Only the picture of a scene, for cards that have their own words. */
@Composable
internal fun SpellScenePicture(scene: String, modifier: Modifier) {
    val context = LocalContext.current
    val picture by produceState<BitmapPainter?>(null, context, scene) {
        value = withContext(Dispatchers.IO) { spellArtworkDecodeSlots.withPermit { decodeArtwork(context, ownSpellScene(scene), LAYER_SIDE) } }?.let { BitmapPainter(it.asImageBitmap()) }
    }
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF0B1A33))) {
        picture?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}

/** Our own scene first; the layers of the complete package only where we have none. */
@Composable
private fun spellBackgrounds(slug: String): List<BitmapPainter> {
    val context = LocalContext.current
    val scene = PatronusAnimal.artwork(slug, LocalPatronus.current)
    return key(context, scene) {
        produceState(emptyList<BitmapPainter>(), context, scene) {
            value = withContext(Dispatchers.IO) {
                spellArtworkDecodeSlots.withPermit {
                    val own = decodeArtwork(context, ownSpellScene(scene), SCENE_SIDE)
                    if (own != null) listOf(own) else (1..3).mapNotNull { decodeArtwork(context, "private_visual/spells/spell_${slug}_background_$it.webp", LAYER_SIDE) }
                }
            }.map { BitmapPainter(it.asImageBitmap()) }
        }.value
    }
}

private const val SCENE_SIDE = 1024
private const val LAYER_SIDE = 384

/** Decoded off the UI thread, two at a time, and never larger than it is going to be shown. */
private val spellArtworkDecodeSlots = Semaphore(2)
private fun decodeArtwork(context: Context, path: String, side: Int): Bitmap? = try {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
    var sample = 1
    while (maxOf(options.outWidth, options.outHeight) / sample > side) sample *= 2
    options.inJustDecodeBounds = false
    options.inSampleSize = sample
    context.assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
} catch (_: IOException) {
    null
}

@Composable
internal fun restorationTitleFont(): FontFamily {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val path = "private_visual/fonts/bluu_next_bold_regular.otf"
            context.assets.open(path).close()
            FontFamily(Font(path, context.assets))
        }.getOrElse { FontFamily.Serif }
    }
}


/** Original-style presentation, isolated from recognition and effects. */

@Composable
internal fun RestorationSpellDetailHeader(
    spellName: String,
    meaning: String,
    steps: List<br.com.mundomagia.domain.LabGesture>,
    modifier: Modifier = Modifier,
) {
    val slug = spellSlug(spellName)

    val backgrounds = spellBackgrounds(slug)

    val titleFont = restorationTitleFont()
    val bodyFont = restorationBodyFont()

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 5f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF010E1F)),
        ) {
            if (backgrounds.isNotEmpty()) {
                backgrounds.forEach { layer ->
                    Image(
                        painter = layer,
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            } else {
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(
                            0f to Color(0xFF1C3270),
                            .55f to Color(0xFF10285E),
                            1f to Color(0xFF010E1F),
                        )
                    )
                )
            }

            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        .55f to Color.Transparent,
                        .78f to Color(0x99010E1F),
                        1f to Color(0xFF010E1F),
                    )
                )
            )

            SpellGestureSymbol(steps, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).fillMaxWidth(.92f).height(150.dp))
        }

        Spacer(Modifier.height(10.dp))

        Text(
            text = spellName,
            modifier = Modifier.fillMaxWidth(),
            fontFamily = titleFont,
            fontSize = 32.sp,
            lineHeight = 38.sp,
            color = Color.White,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(6.dp))

        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = meaning,
                modifier = Modifier.weight(1f),
                style = JustifiedParagraph,
                fontFamily = bodyFont,
                fontSize = 17.sp,
                lineHeight = 24.sp,
                color = Color.White,
            )
            ListenButton(meaning)
        }

        Spacer(Modifier.height(8.dp))
    }
}
