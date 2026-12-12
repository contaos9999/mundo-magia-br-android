package br.com.mundomagia.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class SchoolDestination(val label: String) {
    BOOK("Abrir Livro de Feitiços"),
    TRAINING("Ir ao treinamento"),
    ADVENTURES("Explorar aventuras"),
}

@Composable
internal fun MagicSceneHeader(title: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(contentAlignment = Alignment.BottomStart) {
            Image(
                painter = painterResource(R.drawable.magic_academy_twilight),
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        .36f to Color(0xB00D111B),
                        .76f to Color(0xF20D111B),
                    ),
                ),
            )
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = 144.dp).padding(16.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xD90D111B),
                ) {
                    Text(
                        title,
                        color = Color(0xFFFFF2DA),
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            .semantics { heading() },
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MagicRoomSurface(
    arrivalRequested: Boolean = false,
    onArrived: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    var positioned by remember { mutableStateOf(false) }
    val arrivalHeight = with(LocalDensity.current) { 116.dp.toPx() }
    LaunchedEffect(arrivalRequested, positioned, arrivalHeight) {
        if (arrivalRequested && positioned) {
            requester.bringIntoView(Rect(0f, 0f, 1f, arrivalHeight))
            onArrived()
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth()
            .bringIntoViewRequester(requester)
            .onGloballyPositioned { positioned = true },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}
