package br.com.mundomagia.app

import androidx.compose.foundation.Image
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
internal fun RestorationSpellArtwork(spellName: String) {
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

    val painter = privateVisualPainter(
        "spells/spell_${slug}_background_1.webp"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        if (painter != null) {
            Image(
                painter = painter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth()
                    .aspectRatio(1.8f)
                    .clip(RoundedCornerShape(12.dp))
            )
        } else {
            Spacer(Modifier.height(8.dp))
        }
    }
}
