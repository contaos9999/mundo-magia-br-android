package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.ProtectedSessionAuthority

private enum class Lamp(val title: String, val note: String, val drawing: HomeDrawing) {
    GOOGLE("Está no Google Home", "Já funciona no celular", HomeDrawing.HUB),
    NEW("É nova, na caixa", "Tem o nome Matter", HomeDrawing.NEW_LAMP),
    HUE("É Philips Hue", "Tem uma caixinha branca", HomeDrawing.BRIDGE),
    OTHER("É de outro jeito", "Para um adulto", HomeDrawing.TOOLS),
    ASSISTANT("Home Assistant", "Servidor da casa", HomeDrawing.HUB),
    CONTROLLER("Controlador Matter", "Em outro computador", HomeDrawing.CONTROL),
    PHONE("Matter neste celular", "Experimental", HomeDrawing.NEW_LAMP),
}

/** One question joins the five lamp entries. Every way keeps its own page, PIN and confirmation. */
@Composable
internal fun LampPanel(access: NativeHomeLightAccess?, vault: ParentPinVault, stopEpoch: Int, onStopAll: () -> Unit, authority: ProtectedSessionAuthority, onScenes: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val lamp = Lamp.entries.firstOrNull { it.name == chosen }
    if (lamp == null || lamp == Lamp.OTHER) {
        AccessibleSectionTitle(if (lamp == null) "Qual lâmpada você tem?" else "Como ela está ligada?", large = false)
        MagicGuidance(if (lamp == null) "Toque no desenho parecido." else "Chame um adulto para escolher.",
            details = "Não sabe qual é? Olhe a caixa ou o corpo da lâmpada. Se aparecer Matter, escolha É nova, na caixa. Se ela já acende pelo aplicativo Google Home, escolha Está no Google Home.")
        PictureGrid(if (lamp == null) listOf(Lamp.GOOGLE, Lamp.NEW, Lamp.HUE, Lamp.OTHER) else listOf(Lamp.ASSISTANT, Lamp.CONTROLLER, Lamp.PHONE)) { item ->
            PictureCard(item.title, { onStopAll(); chosen = item.name }, note = item.note) { HomePicture(item.drawing) }
        }
    } else when (lamp) {
        Lamp.GOOGLE -> NativeHomeLightPanel(access, vault, stopEpoch, onStopAll, authority)
        Lamp.NEW -> MatterCommissionPanel(vault, stopEpoch, onStopAll, authority)
        Lamp.ASSISTANT -> HomeIntegrationPanel(vault, stopEpoch, authority, onStopAll)
        Lamp.CONTROLLER -> IndependentMatterPanel(vault, stopEpoch, onStopAll, authority)
        Lamp.PHONE -> EmbeddedMatterPanel(vault, authority, stopEpoch, onStopAll)
        else -> {
            MagicGuidance("A Hue acende com uma cena mágica.", details = "Na cena, escolha Philips Hue e informe o endereço da caixinha branca, a chave e o certificado dela. Cada uso pede o PIN.")
            HomePicture(HomeDrawing.BRIDGE, Modifier.fillMaxWidth().height(130.dp))
            Button(onClick = onScenes, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Ir para Cenas mágicas") }
        }
    }
    if (lamp != null) OutlinedButton(onClick = { onStopAll(); chosen = if (lamp in listOf(Lamp.ASSISTANT, Lamp.CONTROLLER, Lamp.PHONE)) Lamp.OTHER.name else null },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Escolher outra lâmpada") }
}

internal val newLampSteps = listOf(
    MagicStep("Ligue a lâmpada na luz da casa.") { phase -> homeDrawing(HomeDrawing.LAMP, Pen(this, center, size.height / 110f), phase) },
    MagicStep("Ache o código dela na caixa.") { phase ->
        val p = Pen(this, center, size.height / 110f)
        homeDrawing(HomeDrawing.NEW_LAMP, Pen(this, center.copy(x = size.width * .3f), size.height / 110f), phase)
        p.box(androidx.compose.ui.graphics.Color.White, 10f, -26f, 52f, 52f)
        for (y in 0..5) for (x in 0..5) if ((x * 5 + y * 3 + x * y) % 3 != 1) p.box(androidx.compose.ui.graphics.Color.Black, 15f + x * 7f, -21f + y * 7f, 7f, 7f)
    },
    MagicStep("O celular vai pedir para ler o código.") { phase ->
        val p = Pen(this, center, size.height / 110f)
        p.box(DeviceGold, -28f, -46f, 56f, 92f); p.box(androidx.compose.ui.graphics.Color(0xFF12305A), -23f, -40f, 46f, 76f)
        p.box(androidx.compose.ui.graphics.Color.White, -14f, -20f, 28f, 28f); p.line(DeviceGold, -20f, -24f + 36f * phase, 20f, -24f + 36f * phase, 2.5f)
    },
)
