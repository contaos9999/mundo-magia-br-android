package br.com.mundomagia.app

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import java.util.Locale

@Composable
internal fun RestorationSpellArtwork(
    spellName: String,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
) {
    val slug = Normalizer.normalize(
        spellName, Normalizer.Form.NFD
    ).filterNot { character ->
        val type = Character.getType(character)
        type == Character.NON_SPACING_MARK.toInt() ||
        type == Character.COMBINING_SPACING_MARK.toInt() ||
        type == Character.ENCLOSING_MARK.toInt()
    }
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')

    val gesture = privateVisualPainter(
        "gestures/spell_${slug}_image_gesture.png"
    ) ?: privateVisualPainter(
        "gestures/spell_${slug}_spell_path.png"
    )
    val titleFont = restorationTitleFont()
    val layer1 = spellLayerPainter(slug, 1)
    val layer2 = spellLayerPainter(slug, 2)
    val layer3 = spellLayerPainter(slug, 3)
    val shape = RoundedCornerShape(8.dp)
    val action = if (onOpen == null) Modifier else Modifier.clickable(onClick = onOpen)
    Surface(
        modifier = modifier.aspectRatio(9f / 16f).clip(shape).then(action),
        shape = shape,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Box(Modifier.fillMaxSize()) {
            listOfNotNull(layer1, layer2, layer3).forEach { layer ->
                Image(layer, null, Modifier.matchParentSize().scale(1.1f),
                    contentScale = ContentScale.Crop)
            }
            Box(Modifier.matchParentSize().background(
                Brush.verticalGradient(0f to Color.Transparent, .65f to Color.Transparent,
                    1f to Color(0xE6010E1F))
            ))
            if (gesture != null) {
                Image(
                    painter = gesture,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(.65f)
                        .aspectRatio(1f)
                )
            }
            if (onOpen != null) {
                Text(spellName, modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth().padding(horizontal = 15.dp, vertical = 15.dp),
                    textAlign = TextAlign.Center, maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    fontFamily = titleFont,
                    style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Limit decoded pixel cost for the catalogue; private assets remain optional. */
@Composable
private fun spellLayerPainter(slug: String, layer: Int): BitmapPainter? {
    val context = LocalContext.current
    return remember(context, slug, layer) {
        runCatching {
            val path = "private_visual/spells/spell_${slug}_background_${layer}.webp"
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 384) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            context.assets.open(path).use {
                BitmapFactory.decodeStream(it, null, options)?.asImageBitmap()?.let { bitmap -> BitmapPainter(bitmap) }
            }
        }.getOrNull()
    }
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
