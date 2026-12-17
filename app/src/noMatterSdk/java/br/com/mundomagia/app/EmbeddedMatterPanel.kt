package br.com.mundomagia.app

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import br.com.mundomagia.domain.ProtectedSessionAuthority

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun EmbeddedMatterPanel(
    vault: ParentPinVault,
    authority: ProtectedSessionAuthority,
    stopEpoch: Int,
    stopAll: () -> Unit,
) {
    MMBRSectionCard("Disponibilidade do SDK") { Text("Controlador Matter no Android disponível na compilação com SDK nativo.") }
}
