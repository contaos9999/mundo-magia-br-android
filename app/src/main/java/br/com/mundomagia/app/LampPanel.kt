package br.com.mundomagia.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.ProtectedSessionAuthority

private enum class Lamp(val title: String, val note: String, val drawing: HomeDrawing) {
    GOOGLE("Está no Google Home", "Já funciona no celular", HomeDrawing.HUB),
    NEW("É nova, na caixa", "Tem o nome Matter", HomeDrawing.NEW_LAMP),
    ASSISTANT("Está no Home Assistant", "A casa tem um servidor", HomeDrawing.CONTROL),
    HUE("É Philips Hue", "Tem uma caixinha branca", HomeDrawing.BRIDGE),
    OTHER("É de outro jeito", "Para um adulto", HomeDrawing.TOOLS),
    CONTROLLER("Controlador Matter", "Em outro computador", HomeDrawing.CONTROL),
    PHONE("Matter neste celular", "Experimental", HomeDrawing.NEW_LAMP),
}

/** One question joins the five lamp entries. Every way keeps its own page and confirmation. */
@Composable
internal fun LampPanel(access: NativeHomeLightAccess?, stopEpoch: Int, onStopAll: () -> Unit, authority: ProtectedSessionAuthority, onScenes: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val lamp = Lamp.entries.firstOrNull { it.name == chosen }
    fun otherLamp() { onStopAll(); chosen = if (lamp in listOf(Lamp.HUE, Lamp.CONTROLLER, Lamp.PHONE)) Lamp.OTHER.name else null }
    // Before the pages of each lamp, so that their own steps come back first.
    androidx.activity.compose.BackHandler(lamp != null) { otherLamp() }
    val profile = authority.securityContext().profileId
    val context = LocalContext.current
    // A house already joined comes first: its lamps are one tap away.
    val ready = remember(profile, lamp) { LampBook(context, profile).read() != null }
    if (lamp == null && ready) HouseLampsPanel(stopEpoch, onStopAll, authority)
    if (lamp == null || lamp == Lamp.OTHER) {
        AccessibleSectionTitle(if (lamp == null) "Qual lâmpada você tem?" else "Como ela está ligada?", large = false)
        MagicGuidance(if (lamp == null) "Toque no desenho parecido." else "Chame um adulto para escolher.",
            details = "Não sabe qual é? Olhe a caixa ou o corpo da lâmpada. Se aparecer Matter, escolha É nova, na caixa. Se ela já acende pelo aplicativo Google Home, escolha Está no Google Home.")
        PictureGrid(if (lamp == null) listOf(Lamp.GOOGLE, Lamp.NEW, Lamp.ASSISTANT, Lamp.OTHER) else listOf(Lamp.HUE, Lamp.CONTROLLER, Lamp.PHONE)) { item ->
            PictureCard(item.title, { onStopAll(); chosen = item.name }, note = item.note) { HomePicture(item.drawing) }
        }
    } else {
    when (lamp) {
        Lamp.NEW -> R.drawable.lamp_new
        Lamp.GOOGLE, Lamp.PHONE -> R.drawable.lamp_phone
        Lamp.ASSISTANT, Lamp.CONTROLLER -> R.drawable.lamp_hub
        else -> null
    }?.let { scene -> Image(painterResource(scene), null, Modifier.fillMaxWidth().height(200.dp).scenePiece(), contentScale = ContentScale.Crop) }
    when (lamp) {
        Lamp.GOOGLE -> NativeHomeLightPanel(access, stopEpoch, onStopAll, authority)
        Lamp.NEW -> MatterCommissionPanel(stopEpoch, onStopAll, authority) { onStopAll(); chosen = Lamp.GOOGLE.name }
        Lamp.ASSISTANT -> {
            HouseLampsPanel(stopEpoch, onStopAll, authority)
            AdultTools("Escrever tudo à mão") { HomeIntegrationPanel(stopEpoch, authority, onStopAll) }
        }
        Lamp.CONTROLLER -> IndependentMatterPanel(stopEpoch, onStopAll, authority)
        Lamp.PHONE -> EmbeddedMatterPanel(authority, stopEpoch, onStopAll)
        else -> {
            MagicGuidance("A Hue acende com uma cena mágica.", details = "Na cena, escolha Philips Hue e informe o endereço da caixinha branca, a chave e o certificado dela. Cada uso pede uma confirmação.")
            HomePicture(HomeDrawing.BRIDGE, Modifier.fillMaxWidth().height(180.dp))
            Button(onClick = onScenes, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Ir para Cenas mágicas") }
        }
    }
    }
    if (lamp != null) OutlinedButton(onClick = ::otherLamp,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Escolher outra lâmpada") }
}

/** What the code of a lamp looks like. It is not a real one. */
private fun codeCard(p: Pen) {
    p.box(androidx.compose.ui.graphics.Color.White, -26f, -26f, 52f, 52f)
    for (y in 0..5) for (x in 0..5) if ((x * 5 + y * 3 + x * y) % 3 != 1) p.box(androidx.compose.ui.graphics.Color.Black, -21f + x * 7f, -21f + y * 7f, 7f, 7f)
}

internal val newLampSteps = listOf(
    MagicStep("Ligue a lâmpada na luz da casa.") { phase -> lampRoom(((phase - .2f) * 4f).coerceIn(0f, 1f), 1.3f) },
    MagicStep("Ache o código dela na caixa.", R.drawable.bedroom_night) { phase ->
        homeDrawing(HomeDrawing.NEW_LAMP, Pen(this, center.copy(x = size.width * .3f), size.height / 110f), phase)
        codeCard(Pen(this, center.copy(x = size.width * .70f), size.height / 110f))
    },
    MagicStep("O celular vai pedir para ler o código.", R.drawable.bedroom_night) { phase ->
        val p = Pen(this, center.copy(x = size.width * .32f), size.height / 110f)
        codeCard(p); phonePicture(center.copy(x = size.width * .70f), size.height * .95f)
        p.line(DeviceGold, -30f, -24f + 48f * phase, 30f, -24f + 48f * phase, 2.5f)
    },
)
