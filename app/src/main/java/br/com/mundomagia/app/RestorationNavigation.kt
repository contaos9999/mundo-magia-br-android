package br.com.mundomagia.app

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

@Composable
internal fun RestorationNavigation(
    selected: String?,
    onHome: () -> Unit,
    onBook: () -> Unit,
    onWand: () -> Unit,
    onSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 4.dp)) {
            val items = listOf(
                Triple("Início", selected == null, onHome),
                Triple("Livro", selected == "Perfis, livro e escola", onBook),
                Triple("Varinha", selected == "Varinha e caixa", onWand),
                Triple("Ajustes", selected == "Configurações e diagnóstico", onSettings),
            )
            items.forEach { (label, active, action) ->
                Box(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(selected = active, role = Role.Tab, onClick = action)
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(label, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
