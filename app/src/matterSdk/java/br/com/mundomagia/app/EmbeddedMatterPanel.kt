package br.com.mundomagia.app

import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.ProtectedScope
import br.com.mundomagia.domain.ProtectedSessionAuthority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun EmbeddedMatterPanel(
    vault: ParentPinVault,
    authority: ProtectedSessionAuthority,
    stopEpoch: Int,
    stopAll: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Fabric local ainda não aberta nesta sessão.") }
    LaunchedEffect(stopEpoch) { pin = "" }

    AccessibleSectionTitle("Matter no Android")
    OutlinedTextField(
        pin, { pin = it.filter { character -> character in '0'..'9' }.take(6) },
        label = { Text("PIN do responsável") },
        enabled = !busy,
        visualTransformation = PasswordVisualTransformation(),
    )
    Button(enabled = !busy && pin.length == 6, onClick = {
        val pass = pin.toCharArray()
        pin = ""
        busy = true
        stopAll()
        val generation = authority.generation()
        val access = ProtectedScope.MATTER_FABRIC
        val target = "local-fabric"
        scope.launch {
            var grant: ProtectedSessionAuthority.Grant? = null
            try {
                val verified = withContext(Dispatchers.IO) { vault.verify(pass) }
                val issued = authority.issue(generation, access, target, verified, explicit = true)
                grant = issued
                val permitted = { authority.allows(issued, access, target) }
                val ready = withContext(Dispatchers.IO) { EmbeddedMatterFabric.prepare(context, permitted) }
                if (authority.generation() == generation) {
                    status = if (ready) "Fabric própria aberta. Pareamento ainda indisponível."
                    else "Fabric indisponível ou autorização recusada."
                }
            } finally {
                authority.revoke(grant)
                pass.fill('\u0000')
                busy = false
            }
        }
    }) { Text("Preparar fabric local") }
    Text(status)
}
