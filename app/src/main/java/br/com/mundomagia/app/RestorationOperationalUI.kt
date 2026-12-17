package br.com.mundomagia.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val MMBRControlShape = RoundedCornerShape(12.dp)
private val MMBRGold = Color(0xFFB89A58)
private val MMBRInk = Color(0xFF071426)

@Composable internal fun MMBRPrimaryColors() = ButtonDefaults.buttonColors(
    containerColor = MMBRGold, contentColor = MMBRInk)
@Composable internal fun MMBRSecondaryColors() = ButtonDefaults.outlinedButtonColors(
    contentColor = Color(0xFFF2D89D))
@Composable internal fun MMBRChoiceColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color(0xFF101F38), labelColor = Color.White,
    selectedContainerColor = Color(0xFF59471F), selectedLabelColor = Color(0xFFFFE3A3))

@Composable internal fun <T> MMBROptionGrid(items: List<T>, content: @Composable (T) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { item ->
                    Column(Modifier.weight(1f)) { content(item) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable internal fun MMBROperationalFrame(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(
        primary = MMBRGold, onPrimary = MMBRInk,
        primaryContainer = Color(0xFF59471F), onPrimaryContainer = Color(0xFFFFE3A3),
        secondaryContainer = Color(0xFF59471F), onSecondaryContainer = Color(0xFFFFE3A3),
        surface = Color(0xFF0B162A), surfaceVariant = Color(0xFF15243B),
        outline = Color(0xFFB89A58), outlineVariant = Color(0xFF79663D)
    ), typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        Surface(Modifier.fillMaxWidth(), shape = MMBRControlShape,
            color = Color(0xE6091426), border = BorderStroke(1.dp, Color(0xFF79663D))) {
            Column(Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}
