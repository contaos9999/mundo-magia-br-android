package br.com.mundomagia.app

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** First presentation-only restoration slice. No new effect or authorization path. */
@Composable
internal fun RestorationHomeCards(
    onSchool: (SchoolDestination) -> Unit,
    sections: List<String>,
    onSection: (String) -> Unit,
) {
    MagicRoomSurface {
        AccessibleSectionTitle("Sua jornada")
        SchoolDestination.entries.forEach { destination ->
            Button(
                onClick = { onSchool(destination) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text(destination.label) }
        }
    }
    AccessibleSectionTitle("Explore")
    sections.forEach { title ->
        OutlinedButton(
            onClick = { onSection(title) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) { Text(title) }
    }
}

private data class RestorationNavItem(
    val label: String,
    @DrawableRes val icon: Int,
    val active: Boolean,
    val action: () -> Unit,
)

@Composable
internal fun RestorationNavigation(
    selected: String?,
    selectedDestination: SchoolDestination?,
    onBook: () -> Unit,
    onMultiplayer: () -> Unit,
    onDevices: () -> Unit,
    onProfile: () -> Unit,
) {
    val shape = RoundedCornerShape(36.dp)

    val items = listOf(
        RestorationNavItem(
            "Livro de feitiços",
            R.drawable.obj_openbook,
            selected == "Perfis, livro e escola" &&
                selectedDestination == SchoolDestination.BOOK,
            onBook,
        ),
        RestorationNavItem(
            "Duelos",
            R.drawable.obj_wands,
            selected == "Multiplayer",
            onMultiplayer,
        ),
        RestorationNavItem(
            "Varinha",
            R.drawable.obj_d_wand,
            selected == "Varinha e caixa",
            onDevices,
        ),
        RestorationNavItem(
            "Perfil",
            R.drawable.obj_pupil,
            selected == "Perfis, livro e escola" &&
                selectedDestination == null,
            onProfile,
        ),
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.radialGradient(
                    listOf(
                        Color(0xFF434343),
                        Color(0xFF1B1B1C),
                    )
                )
            )
            .selectableGroup()
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 68.dp)
                    .clip(shape)
                    .then(
                        if (item.active)
                            Modifier.background(
                                Brush.radialGradient(
                                    listOf(
                                        Color(0xFF777779),
                                        Color(0xFF333334),
                                    )
                                )
                            )
                        else Modifier
                    )
                    .selectable(
                        selected = item.active,
                        role = Role.Tab,
                        onClick = item.action,
                    )
                    .semantics {
                        contentDescription = item.label
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(Modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(item.icon),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(38.dp).alpha(if (item.active) 1f else .72f),
                    )
                    // Four labels share the width: beyond this size the words would be cut. The screen reader always has the whole name.
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                            density.density, density.fontScale.coerceAtMost(1.2f)),
                    ) {
                        Text(
                            text = item.label,
                            modifier = Modifier.padding(horizontal = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = if (item.active)
                                Color.White
                            else Color.White.copy(alpha = .8f),
                        )
                    }
                }
            }
        }
    }
}
