package br.com.mundomagia.app

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrainingRoomTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val profile = ProfileRow("treino", "Aprendiz", "RIGHT")
    private fun database() = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
        .also { runBlocking { it.dao().createProfile(profile) } }
    private fun shape(gesture: LabGesture) = gesturePoints(gesture, Offset.Zero, .68f)
    private fun exists(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun waitText(text: String) = compose.waitUntil(15000) { exists(hasText(text)) }

    @Test fun onlyRealDrawingsLightTheStarsAndTheProfessorLeadsToTheMovement() {
        val db = database()
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        authority.bindProfile(profile.id)
        val attempts = mutableIntStateOf(0)
        val suggested = mutableStateOf<String?>(null)
        val map = mutableStateOf(false)
        val journey = GestureGameJourneySupport(compose)
        try {
            compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
                if (map.value) MovementStarMap(db, profile, attempts.intValue) { suggested.value = it.id; map.value = false }
                else MovementTrainingPanel(db, profile, attempts.intValue, true, .85, authority, suggested.value, {}) {
                    attempts.intValue = db.dao().attempts(profile.id)
                }
            } } }
            // With no history the professor starts from the first movement.
            waitText("Treinar cima")
            compose.onNodeWithText("Treinar cima").performScrollTo().performClick()
            val pad = "Área de treino simulado. Gesto cima"
            journey.draw(pad, shape(LabGesture.CIRCLE))
            waitText("Esse foi outro movimento. Siga a linha dourada.")
            assertEquals(0, runBlocking { db.dao().successes(profile.id) })
            journey.draw(pad, shape(LabGesture.UP))
            waitText("Muito bem! Você fez o movimento.")
            assertEquals(1, runBlocking { db.dao().successes(profile.id) })
            assertEquals(2, runBlocking { db.dao().attempts(profile.id) })

            // Opening the map or a card never adds a training.
            compose.runOnIdle { map.value = true }
            waitText("1 de 30 estrelas acesas")
            compose.onNode(hasText("Círculo") and hasClickAction()).performScrollTo().performClick()
            waitText("Movimento: círculo")
            assertEquals(2, runBlocking { db.dao().attempts(profile.id) })
        } finally { db.close() }
    }

    @Test fun starsStopAtFiveAndNeverComeFromMisses() {
        assertEquals(listOf(0, 1, 5, 5), listOf(0, 1, 5, 900).map(::movementStars))
    }

    @Test fun duelIsPlayedToTheEndWithDrawings() {
        val db = database()
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch = mutableIntStateOf(authority.bindProfile(profile.id))
        val vault = ParentPinVault(context)
        val journey = GestureGameJourneySupport(compose)
        try {
            assertEquals(DuelMove.entries.toSet(), duelGestures.keys)
            assertEquals(3, duelGestures.values.toSet().size)
            compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
                VirtualDuelPanel(db, profile, listOf(profile), true, { epoch.intValue = authority.revokeAll() }, epoch.intValue,
                    LocalContext.current as ComponentActivity, vault, authority)
            } } }
            compose.onNodeWithText("Iniciar duelo").performScrollTo().performClick()
            waitText("Agora é a vez de Aprendiz")
            val pad = "Área de treino simulado"
            // Another movement is only a hint: the turn and the life do not change.
            journey.draw(pad, shape(LabGesture.LEFT))
            waitText("Quase! Faça um dos três desenhos.")
            assertEquals(2, compose.onAllNodesWithText("100 de vida").fetchSemanticsNodes().size)
            // The guardian always answers, so each drawing completes one round.
            val moves = listOf(DuelMove.DEFEND, DuelMove.REST) + List(8) { DuelMove.ATTACK }
            val ended = hasText("Aprendiz venceu") or hasText("Guardião virtual venceu") or hasText("Empate")
            for (move in moves) {
                if (exists(ended)) break
                journey.draw(pad, shape(duelGestures.getValue(move)))
                compose.waitUntil(15000) { exists(hasText(duelMoveStory("Aprendiz", move), substring = true)) }
                compose.waitForIdle()
            }
            assertTrue("O duelo não terminou", exists(ended))
            compose.waitUntil(15000) { runBlocking { DuelResultStore.rankings(db).confirmed.isNotEmpty() || exists(hasText("Guardião virtual venceu", substring = true)) } }
        } finally { compose.runOnIdle { epoch.intValue = authority.revokeAll() }; db.close() }
    }
}
