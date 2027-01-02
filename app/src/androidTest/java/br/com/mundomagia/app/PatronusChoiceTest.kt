package br.com.mundomagia.app

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.OpenCasterMediaPreferences
import br.com.mundomagia.domain.PatronusAnimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PatronusChoiceTest {
    @get:Rule val compose = screenRule()
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun theAnimalIsChosenAndChangedAtAnyTime() {
        var animal by mutableStateOf<PatronusAnimal?>(null)
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { PatronusPicker(animal, true) { animal = it } } } }
        fun tap(text: String) = compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("Escolha o animal que vai proteger você.").assertExists()
        tap("Escolher meu Patrono"); tap("Fênix")
        compose.runOnIdle { assertEquals(PatronusAnimal.PHOENIX, animal) }
        compose.onNodeWithText("Seu Patrono é: Fênix.").assertExists()
        tap("Trocar meu Patrono")
        compose.onNode(hasText("Fênix") and hasClickAction()).performScrollTo().assertIsSelected()
        tap("Lontra")
        compose.runOnIdle { assertEquals(PatronusAnimal.OTTER, animal) }
        compose.onNodeWithText("Seu Patrono é: Lontra.").assertExists()
    }

    @Test fun eachProfileKeepsItsOwnAnimalAndTheBackupCarriesIt() {
        val one = UUID.randomUUID().toString(); val other = UUID.randomUUID().toString()
        val store = ExperienceMediaPreferences(context)
        assertNull(store.read(one).animal)
        assertTrue(store.save(one, store.read(one).copy(animal = PatronusAnimal.SWAN)))
        assertTrue(store.save(one, store.read(one).copy(mishapVideos = true)))
        assertEquals(OpenCasterMediaPreferences.Value(mishapVideos = true, animal = PatronusAnimal.SWAN), ExperienceMediaPreferences(context).read(one))
        assertNull(store.read(other).animal)
        val text = PortableExperienceCodec.media(store.read(one))
        assertEquals(store.read(one), PortableExperienceCodec.media(text))
        assertEquals("1|NONE|-|0", PortableExperienceCodec.media(OpenCasterMediaPreferences.Value()))
        assertTrue(runCatching { PortableExperienceCodec.media("1|NONE|-|0|dragao") }.isFailure)
    }

    @Test fun everyAnimalHasItsPictureAndItsFilm() {
        val films = SpellFilms(context)
        val shown = (PatronusAnimal.entries + null).map { animal ->
            val scene = ownSpellScene(PatronusAnimal.artwork(PatronusAnimal.SPELL, animal))
            assertNotNull(scene, context.assets.open(scene).use(BitmapFactory::decodeStream))
            val film = requireNotNull(films.resolve(PatronusAnimal.SPELL, animal)) { scene }
            assertTrue(film.file.length() > 50_000)
            film.file.name
        }
        assertEquals(14, PatronusAnimal.entries.size)
        assertEquals(PatronusAnimal.entries.size, shown.toSet().size)
        assertEquals("expecto_patronum_cervo.mp4", shown.last())
    }
}
