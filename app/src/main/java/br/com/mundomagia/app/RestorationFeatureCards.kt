package br.com.mundomagia.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class RestorationFeature(
    val id: String,
    val title: String,
    val artwork: String = id,
)

@Composable
internal fun RestorationFeatureGrid(
    features: List<RestorationFeature>,
    onOpen: (String) -> Unit,
) {
    val fontScale=LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val columns=if(maxWidth<300.dp||fontScale>=1.35f)1 else 2
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        features.chunked(columns).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { feature ->
                    RestorationFeatureCard(
                        feature = feature,
                        modifier = Modifier.weight(1f),
                        onClick = { onOpen(feature.id) },
                    )
                }

                if (pair.size < columns) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    }
}

@Composable
private fun RestorationFeatureCard(
    feature: RestorationFeature,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)

    val artwork = privateVisualPainter(
        "menus/${feature.artwork}.webp"
    ) ?: privateVisualPainter(
        "hogwarts_generic_background.webp"
    ) ?: painterResource(
        R.drawable.magic_academy_twilight
    )

    Box(
        modifier = modifier
            .aspectRatio(4f / 3f)
            .clip(shape)
            .background(Color(0xFF07152C))
            .border(
                1.dp,
                Color(0xFFB89A58),
                shape
            )
            .clickable(
                role = Role.Button,
                onClickLabel = "Abrir ${feature.title}",
                onClick = onClick
            ),
    ) {
        Image(
            painter = artwork,
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
        )

        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    .40f to Color.Transparent,
                    .72f to Color(0x88000917),
                    1f to Color(0xF2000917),
                )
            )
        )

        if (feature.id == "ABOUT") {
            // Information mark; the title below carries the accessible name.
            Box(
                Modifier.align(Alignment.Center).size(56.dp).clearAndSetSemantics { }
                    .background(Color(0xCC07152C), CircleShape)
                    .border(2.dp, Color(0xFFE2C17F), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("i", fontSize = 30.sp, color = Color(0xFFE2C17F)) }
        }

        Text(
            text = feature.title,
            style = MaterialTheme.typography.titleLarge,
            fontSize = 18.sp,
            lineHeight = 21.sp,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(10.dp),
        )
    }
}


/** Technical tools, out of the way of the child. Opened from Configurações. */
internal val guardianFeatures = listOf(RestorationFeature("backup", "Backup e restauração", "backup"),
    RestorationFeature("media_tools", "Vídeos e sons extras", "media"),
    RestorationFeature("room_server", "Servidor da sala privada", "private_room"),
    RestorationFeature("simulator", "Simulador e calibração", "simulator"))

internal val restorationHomeFeatures = listOf(RestorationFeature("TRAINING", "Treinamento", "training"),
RestorationFeature("BOOK", "Livro de feitiços", "book"),
RestorationFeature("ADVENTURES", "Aventuras", "adventures"),
RestorationFeature("SCHOOL", "Perfil", "profile"),
RestorationFeature("MULTIPLAYER", "Multiplayer", "multiplayer"),
RestorationFeature("WAND", "Dispositivos", "wand"),
RestorationFeature("HOME", "Casa encantada", "home"),
RestorationFeature("TV", "Televisões", "tv"),
RestorationFeature("VISUAL", "Efeitos e realidade aumentada", "visual"),
RestorationFeature("SETTINGS", "Configurações", "settings"),
RestorationFeature("ABOUT", "Sobre", "about"))

/** The room keeps the picture of the card that opened it. */
internal fun restorationSceneArtwork(category: String): String? = when(category) {
    "training", "adventures", "book", "profile" -> category
    "ADVENTURE_SCENES" -> "scenes"
    else -> restorationHomeFeatures.firstOrNull { it.id == category }?.artwork
}

/** "Sala privada" only exists when an adult has already set the family's server. */
internal fun visibleSubFeatures(category: String, roomServer: String?) =
    restorationSubFeatures(category).filter { it.id != "private_room" || roomServer != null }

internal fun restorationSubFeatures(category: String): List<RestorationFeature> = when(category) {
    "training" -> listOf(RestorationFeature("gesture", "Prática gestual", "gesture"),
RestorationFeature("performance", "Desempenho", "performance"),
RestorationFeature("training_duel", "Duelo de treinamento", "arena"),
RestorationFeature("practice_settings", "Configurações de treino", "practice_settings"))
    "profile" -> listOf(RestorationFeature("my_profile", "Meu perfil", "profile"),
RestorationFeature("companion", "Companheiro mágico", "companion"),
RestorationFeature("personal_spells", "Meus feitiços", "personal_spells"))
    "adventures" -> listOf(RestorationFeature("school", "Escola de magia", "school"),
RestorationFeature("minigames", "Minijogos", "minigames"),
RestorationFeature("missions", "Missões e aventuras", "missions"))
    "MULTIPLAYER" -> listOf(RestorationFeature("arena", "Arena local", "arena"),
RestorationFeature("lan", "Duelo em rede", "lan"),
RestorationFeature("private_room", "Sala privada", "private_room"))
    "WAND" -> listOf(RestorationFeature("wand_control", "Conectar e controlar varinha", "wand"),
RestorationFeature("wand_diag", "Estado e diagnóstico", "diagnostic"))
    "HOME" -> listOf(RestorationFeature("virtual_home", "Casa virtual", "home"),
RestorationFeature("integration", "Integrações", "integration"),
RestorationFeature("scenes", "Cenas mágicas", "scenes"),
RestorationFeature("home_diag", "Diagnóstico residencial", "diagnostic"),
RestorationFeature("commission", "Parear Matter", "matter"),
RestorationFeature("independent_matter", "Matter independente", "matter_independent"),
RestorationFeature("embedded_matter", "Matter integrado", "matter_embedded"),
RestorationFeature("lighting", "Iluminação", "lighting"),
RestorationFeature("schedule", "Agendamento", "schedule"))
    "TV" -> listOf(RestorationFeature("tv_probe", "Detectar TVs", "tv"),
RestorationFeature("lg", "TV LG", "lg"),
RestorationFeature("atv", "Android TV", "atv"))
    "VISUAL" -> listOf(RestorationFeature("effects", "Caça aos símbolos", "visual"),
RestorationFeature("media", "Galeria de magias", "media"),
RestorationFeature("camera", "Realidade aumentada", "camera"))
    "SETTINGS" -> listOf(RestorationFeature("pin", "Segurança e PIN", "pin"),
RestorationFeature("preferences", "Preferências e acessibilidade", "settings"),
RestorationFeature("diagnostics", "Diagnóstico técnico", "diagnostic"),
RestorationFeature("guardian", "Área do responsável", "pin"))
    else -> emptyList()
}
