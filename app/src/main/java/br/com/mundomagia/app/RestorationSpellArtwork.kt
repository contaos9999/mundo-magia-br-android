package br.com.mundomagia.app

import androidx.compose.ui.graphics.painter.Painter

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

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
import androidx.compose.ui.graphics.ColorFilter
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    val gesture = restorationGesturePainter("gestures/spell_${slug}_image_gesture.png"
    ) ?: restorationGesturePainter("gestures/spell_${slug}_spell_path.png"
    )

    val titleFont = restorationTitleFont()
    val layer1 = spellLayerPainter(slug, 1)
    val layer2 = spellLayerPainter(slug, 2)
    val layer3 = spellLayerPainter(slug, 3)
    val backgrounds = listOfNotNull(layer1, layer2, layer3)
    val hasArtwork = backgrounds.isNotEmpty()

    val shape = RoundedCornerShape(8.dp)
    val action = if (onOpen == null) Modifier else Modifier.clickable(role=Role.Button,onClickLabel="Abrir $spellName",onClick=onOpen)

    Surface(
        modifier = modifier
            .aspectRatio(9f / 16f)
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
                        .62f to Color.Transparent,
                        1f to Color(0xE6010E1F),
                    )
                )
            )

            if (!hasArtwork && gesture != null) {
                Image(
                    painter = gesture,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(.58f)
                        .aspectRatio(1f),
                )
            } else if (gesture != null) {
                Image(
                    painter = gesture,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(.65f)
                        .aspectRatio(1f),
                )
            }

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

/** Decode sampled catalogue layers off the UI thread; keep at most two decodes active. */
private val spellArtworkDecodeSlots=Semaphore(2)
@Composable
private fun spellLayerPainter(slug: String, layer: Int): BitmapPainter? {
    val context=LocalContext.current
    return key(context,slug,layer){
        produceState<BitmapPainter?>(initialValue=null,context,slug,layer){
            val bitmap=withContext(Dispatchers.IO){spellArtworkDecodeSlots.withPermit{
                runCatching {
                    val path="private_visual/spells/spell_${slug}_background_${layer}.webp"
                    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                    context.assets.open(path).use{BitmapFactory.decodeStream(it,null,bounds)}
                    var sample=1
                    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>384)sample*=2
                    val options=BitmapFactory.Options().apply{inSampleSize=sample}
                    context.assets.open(path).use{BitmapFactory.decodeStream(it,null,options)}
                }.getOrNull()
            }}
            value=bitmap?.asImageBitmap()?.let{BitmapPainter(it)}
        }.value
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


/** Original-style presentation, isolated from recognition and effects. */

@Composable
internal fun RestorationSpellDetailHeader(
    spellName: String,
    meaning: String,
    modifier: Modifier = Modifier,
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

    val symbol = restorationGesturePainter("gestures/spell_${slug}_image_gesture.png"
    )

    val trajectory = restorationGesturePainter("gestures/spell_${slug}_spell_path.png"
    )

    val layer1 = spellLayerPainter(slug, 1)
    val layer2 = spellLayerPainter(slug, 2)
    val layer3 = spellLayerPainter(slug, 3)
    val backgrounds = listOfNotNull(layer1, layer2, layer3)

    val titleFont = restorationTitleFont()
    val bodyFont = restorationBodyFont()

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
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
                        .65f to Color.Transparent,
                        1f to Color(0xFF010E1F),
                    )
                )
            )

            val guide = symbol ?: trajectory

            if (guide != null) {
                Image(
                    painter = guide,
                    contentDescription = "Símbolo de $spellName",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(.50f)
                        .heightIn(max = 105.dp)
                        .padding(bottom = 14.dp),
                )
            }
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

        Text(
            text = meaning,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            fontFamily = bodyFont,
            fontSize = 17.sp,
            lineHeight = 24.sp,
            color = Color.White,
            textAlign = TextAlign.Center,
        )

        if (trajectory != null) {
            Spacer(Modifier.height(12.dp))

            Text(
                text = "Movimento do feitiço",
                fontFamily = bodyFont,
                fontSize = 17.sp,
                lineHeight = 24.sp,
                color = Color.White,
            )

            Spacer(Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth(.76f)
                    .height(140.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0x22000000)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = trajectory,
                    colorFilter = ColorFilter.tint(Color.White),
                    contentDescription = "Trajetória de $spellName",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}


@Composable
private fun restorationGesturePainter(
    path: String,
): Painter? {
    val bitmap = privateVisualPainter(path)

    if (bitmap != null) return bitmap

    val file = path
        .substringAfterLast('/')
        .removeSuffix(".png") + ".xml"

    return restorationGestureVectorPainter(file)
}
