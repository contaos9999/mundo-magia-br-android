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
    MMBRSectionCard("Disponibilidade do SDK") { MagicGuidance("O controlador Matter exige uma versão do aplicativo com o SDK nativo. Nenhum comando será enviado por esta opção.") }
}
