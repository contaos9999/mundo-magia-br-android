package br.com.mundomagia.app

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.core.app.ActivityOptionsCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Phase 6: portrait, living Aurora, spell workshop and the three-step copy. */
@RunWith(AndroidJUnit4::class)
class ProfileScreensTest {
    @get:Rule val compose = screenRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val journey = GestureGameJourneySupport(compose)
    private val id = UUID.randomUUID().toString()

    private fun database() = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
    private fun screen(content: @Composable () -> Unit) =
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { content() } } }
    private fun await(text: String) = compose.waitUntil(20_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun aWizardAnswersOneQuestionAtATime() {
        var saved: Triple<String, Boolean, String>? = null
        var heard = ""
        screen { ProfileEditor(null, true, { heard = it }, null) { name, left, house -> saved = Triple(name, left, house) } }
        compose.onNodeWithText("Continuar").assertIsNotEnabled()
        compose.onNodeWithText("Apelido do perfil").performTextInput("Luna")
        journey.click("Continuar")
        journey.click("Canhoto")
        journey.click("Continuar")
        compose.onNodeWithText("Criar perfil").assertIsNotEnabled()
        journey.click("Corvinal")
        journey.click("Criar perfil")
        assertEquals(Triple("Luna", true, "ravenclaw"), saved)
        assertEquals("ravenclaw", heard)
    }

    @Test fun auroraAnswersATouchAndTheShelfTellsHowToWin() {
        val db = database()
        val profile = ProfileRow(id, "Aprendiz", "RIGHT")
        try {
            runBlocking {
                db.dao().createProfile(profile)
                db.dao().recordAttempt(PracticeRow(UUID.randomUUID().toString(), id, LabGesture.UP.id, true, true, 1))
            }
            screen { CompanionPanel(db, profile) }
            await("Estante de medalhas")
            compose.onNodeWithText("Aurora está pronta para aprender com você.").assertExists()
            compose.onNodeWithContentDescription("Aurora, a coruja mágica").performScrollTo().performClick()
            compose.onNodeWithText("Que bom te ver!").assertExists()
            compose.onNodeWithText("1 de 10 medalhas").assertExists()
            journey.click("Primeiro traço")
            compose.onNodeWithText("Conquistada! Concluir um treino aceito.").assertExists()
            journey.click("Explorador")
            compose.onNodeWithText("Como ganhar: Concluir uma aventura.").assertExists()
            journey.click("Separar as medalhas")
            journey.click("Já ganhei")
            compose.onNodeWithText("Explorador").assertDoesNotExist()
            compose.onNodeWithText("Primeiro traço").assertExists()
        } finally { db.close() }
    }

    @Test fun aSpellIsBornInTheWorkshopAndOnlyThePinStoresIt() {
        val db = database()
        val profile = ProfileRow(id, "Aprendiz", "RIGHT")
        val space = "atelier-" + UUID.randomUUID()
        val vault = ParentPinVault(context, space)
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch = mutableIntStateOf(authority.bindProfile(id))
        val speech = LocalSpeechLab(context, authority)
        fun stored() = runBlocking { db.dao().personalSpells(id) }
        try {
            assertTrue(vault.enroll("123456".toCharArray(), "123456".toCharArray()))
            runBlocking { db.dao().createProfile(profile) }
            screen { PersonalSpellPanel(db, profile, vault, epoch.intValue, { epoch.intValue = authority.revokeAll() }, speech, authority) }
            await("Seu livro está vazio. Vamos criar o primeiro feitiço?")
            journey.click("Criar feitiço")
            compose.onNodeWithContentDescription("Caldeirão mágico: vazio").assertExists()
            journey.click("cima")
            journey.click("Continuar")
            compose.onNodeWithText("cima").assertDoesNotExist()
            journey.click("círculo")
            journey.click("Continuar")
            journey.click("Estrela")
            compose.onNodeWithContentDescription("Caldeirão mágico: cima, círculo, Estrela").assertExists()
            journey.click("Continuar")
            compose.onNodeWithText("Nome do feitiço").performTextInput("Lumos")
            compose.onNodeWithText("Já existe um feitiço com nome parecido. Invente outro.").assertExists()
            compose.onNodeWithText("Continuar").assertIsNotEnabled()
            compose.onNodeWithText("Nome do feitiço").performTextReplacement("Estrela Serena")
            journey.click("Continuar")
            journey.click("Desenhar meu feitiço")
            val up = (0..20).map { Offset(0f, .3f - .03f * it) }
            val circle = (0..40).map { val a = -PI / 2 + 2 * PI * it / 40; Offset((cos(a) * .3).toFloat(), (sin(a) * .3).toFloat()) }
            repeat(2) { round ->
                journey.draw("Área de treino simulado. Gesto cima", up)
                compose.onNodeWithText("Movimentos: ${round * 2 + 1}/4").assertExists()
                journey.draw("Área de treino simulado. Gesto círculo", circle)
            }
            await("Seu feitiço nasceu! Chame um adulto para guardar.")
            compose.onNodeWithText("PIN do responsável").performScrollTo().performTextInput("000000")
            journey.click("Autorizar e salvar feitiço")
            journey.acknowledge("Registro recusado. Confira o PIN e os conflitos.")
            assertTrue(stored().isEmpty())
            compose.onNodeWithText("PIN do responsável").performScrollTo().performTextInput("123456")
            journey.click("Autorizar e salvar feitiço")
            await("Praticar feitiço")
            assertEquals(listOf("Estrela Serena", "UP", "CIRCLE", "STAR"), stored().single().let { listOf(it.name, it.firstGesture, it.secondGesture, it.effect) })
        } finally {
            compose.runOnIdle { speech.close() }
            db.close(); context.deleteSharedPreferences(space)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("mundomagia.test.$space") }
        }
    }

    @Test fun spellsKeptFromOlderVersionsStillOpen() {
        val db = database()
        val profile = ProfileRow(id, "Aprendiz", "RIGHT")
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch = mutableIntStateOf(authority.bindProfile(id))
        val speech = LocalSpeechLab(context, authority)
        val good = PersonalSpell(UUID.randomUUID().toString(), id, "Estrela Serena", LabGesture.UP, LabGesture.CIRCLE, PersonalEffect.STAR)
        // Its name now belongs to a spell of the book: it is kept, shown and can be mended.
        val broken = PersonalSpell(UUID.randomUUID().toString(), id, "Glacius", LabGesture.UP, LabGesture.LEFT, PersonalEffect.FLOWER)
        try {
            runBlocking {
                db.dao().createProfile(profile)
                listOf(good, broken).forEach { db.dao().insertPersonalSpell(PersonalSpellStore.row(it)) }
            }
            screen { PersonalSpellPanel(db, profile, ParentPinVault(context), epoch.intValue, { epoch.intValue = authority.revokeAll() }, speech, authority) }
            await("Estrela Serena")
            compose.onNodeWithText("Precisa de conserto").assertExists()
            journey.click("Estrela Serena")
            journey.click("Praticar feitiço")
            compose.onNodeWithText("Iniciar prática pessoal").assertExists()
            repeat(2) { journey.click("Voltar aos meus feitiços") }
            journey.click("Glacius")
            compose.onNodeWithText("Este feitiço precisa de conserto. Chame um adulto.").assertExists()
            compose.onNodeWithText("Praticar feitiço").assertDoesNotExist()
            compose.onNodeWithText("Editar feitiço").assertExists()
        } finally { compose.runOnIdle { speech.close() }; db.close() }
    }

    @Test fun theCopyIsKeptAndBroughtBackInThreeSteps() {
        val from = database()
        val to = database()
        val file = File(context.cacheDir, "copia-$id.mmb")
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        authority.bindProfile(id)
        val shown = mutableStateOf(from)
        // Stands for the system file picker, which belongs to Android.
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                dispatchResult(requestCode, Uri.fromFile(file))
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val password = "senha longa de teste"
        try {
            runBlocking {
                from.dao().createProfile(ProfileRow(id, "Luna", "LEFT", "ravenclaw"))
                from.dao().insertPersonalSpell(PersonalSpellStore.row(PersonalSpell(UUID.randomUUID().toString(), id, "Estrela Serena", LabGesture.UP, LabGesture.CIRCLE, PersonalEffect.STAR)))
            }
            screen { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { LocalBackupPanel(shown.value, { authority.revokeAll() }, authority) } }
            compose.onNodeWithText("Passo 1 de 3").assertExists()
            journey.click("Guardar uma cópia")
            compose.onNodeWithText("Passo 2 de 3").assertExists()
            journey.click("Escolher onde guardar")
            compose.onNodeWithText("Passo 3 de 3").assertExists()
            compose.onNodeWithText("Senha do arquivo (mínimo 12 caracteres)").performTextInput(password)
            compose.onNodeWithText("Digite a senha de novo").performTextInput("outra")
            compose.onNodeWithText("As duas senhas estão diferentes.").assertExists()
            compose.onNodeWithText("Guardar a cópia").assertIsNotEnabled()
            compose.onNodeWithText("Digite a senha de novo").performTextReplacement(password)
            journey.click("Guardar a cópia")
            journey.acknowledge("Backup cifrado salvo. Guarde a senha separadamente.")
            assertTrue(file.length() > 0)
            compose.runOnIdle { shown.value = to }
            journey.click("Trazer de volta")
            journey.click("Escolher o arquivo")
            compose.onNodeWithText("Senha do arquivo (mínimo 12 caracteres)").performTextInput("senha errada demais")
            journey.click("Trazer os perfis")
            journey.acknowledge("Importação recusada: contexto, senha, integridade, versão ou conflito.")
            assertTrue(runBlocking { to.dao().profiles() }.isEmpty())
            journey.click("Escolher o arquivo")
            compose.onNodeWithText("Senha do arquivo (mínimo 12 caracteres)").performTextInput(password)
            journey.click("Trazer os perfis")
            journey.acknowledge("Importados 1 perfis, sem substituir os existentes.")
            assertEquals(runBlocking { from.dao().profiles() }, runBlocking { to.dao().profiles() })
            assertEquals(runBlocking { from.dao().personalSpells(id) }, runBlocking { to.dao().personalSpells(id) })
        } finally { file.delete(); from.close(); to.close() }
    }
}
