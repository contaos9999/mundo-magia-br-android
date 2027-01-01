package br.com.mundomagia.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException

/** The mission of today for this wizard, or null while it is not known. Looked at again whenever something was saved. */
@Composable
internal fun todayMission(db: LocalDatabase, profileId: String?): HouseJourney.Today? {
    var today by remember(profileId) { mutableStateOf<HouseJourney.Today?>(null) }
    LaunchedEffect(db, profileId) {
        if (profileId == null) return@LaunchedEffect
        try {
            db.dao().companionFacts(profileId).collect { if (it != null) today = HouseJourney.look(db, profileId) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { today = null }
    }
    return today
}

/** The letter that hangs in the castle: one line, one touch. */
@Composable
internal fun MissionSign(today: HouseJourney.Today, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier.clip(shape).clickable(role = Role.Button, onClickLabel = "Abrir a carta", onClick = onClick).heightIn(min = 48.dp)
            .shadow(14.dp, shape, ambientColor = CastleLight, spotColor = CastleLight)
            .background(Brush.horizontalGradient(listOf(Color(0xFFFBEFCB), Color(0xFFE9CF94))), shape).border(BorderStroke(1.5.dp, Color(0xFF8A5A1E)), shape)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        PictureTile(if (today.settled) AdventurePicture.MEDAL else AdventurePicture.LETTER, Modifier.size(34.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(if (today.settled) "Missão de hoje cumprida" else "Missão de hoje", color = Color(0xFF3A2208), style = MaterialTheme.typography.titleMedium)
            if (!today.settled) Text(today.mission.title, color = Color(0xFF5A3B14), style = MaterialTheme.typography.bodyMedium.copy(textAlign = TextAlign.Start))
        }
    }
}

private fun missionPicture(mission: DailyMission) = when (mission.kind) {
    MissionKind.STORY -> storyStages.getValue(mission.story!!.id).before
    MissionKind.PRACTICE -> R.drawable.castle_ceremony
    MissionKind.DUEL -> R.drawable.castle_duels
    MissionKind.LESSON -> R.drawable.castle_library
}

/** A letter in front of the place where the mission happens. */
@Composable
internal fun MissionLetter(today: HouseJourney.Today, house: String, onGo: (DailyMission) -> Unit, onClose: () -> Unit) {
    val motion = LocalMagicMotion.current
    val stop = LocalMagicEmergency.current
    val mission = today.mission
    StoryTheater(onClose) {
        Box(Modifier.fillMaxSize().testTag("mission-letter")) {
            CastlePicture(missionPicture(mission), Modifier.matchParentSize(), motion) { phase -> floatingDust(phase * 3f % 1f, 30) }
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to CastleNight.copy(alpha = .6f), .25f to Color.Transparent, 1f to CastleNight.copy(alpha = .75f)))
                .safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    OutlinedButton(onClose, Modifier.heightIn(min = 48.dp)) { Text("Voltar ao castelo") }
                    if (stop != null) AccessibleEmergencyStop { stop(); onClose() }
                }
                CastlePage(Modifier.weight(1f), above = { CastleTitle("A missão de hoje") }) {
                    val shape = RoundedCornerShape(10.dp)
                    Column(
                        Modifier.fillMaxWidth().widthIn(max = 560.dp).shadow(18.dp, shape).background(Brush.verticalGradient(listOf(Color(0xFFFBF1D3), Color(0xFFE8D09A))), shape)
                            .border(2.dp, Color(0xFF8A5A1E), shape).padding(horizontal = 18.dp, vertical = 16.dp),
                        Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
                    ) {
                        CompositionLocalProvider(LocalContentColor provides Color(0xFF3A2208)) {
                            Text(mission.title, Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                            StoryText(mission.text, mission.title + ". " + mission.text, Color(0xFF8A5A1E))
                            if (mission.goal > 1 && !today.settled) MagicProgressTrack("${today.done} de ${mission.goal} feitos", today.done, mission.goal, Color(0xFF8A5A1E))
                            val home = houseOptions.firstOrNull { it.id == house }?.label
                            Text("Vale ${HouseDeed.MISSION.points} pontos" + if (home != null) " para a casa $home." else ".", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                            if (today.settled) MagicAchievementSeal(true)
                        }
                    }
                    if (today.settled) {
                        CastleLine("Muito bem! Amanhã chega outra carta.")
                        CastleGoldButton("Continuar no castelo", onClose)
                    } else {
                        CastleGoldButton("Ir agora") { onGo(mission) }
                        CastleLine("Sem pressa: se não der hoje, você não perde nada.")
                    }
                }
            }
        }
    }
}
