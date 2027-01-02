package br.com.mundomagia.app

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.CanonicalSpell62
import br.com.mundomagia.domain.PatronusAnimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SpellSceneTest {
    private val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets

    /** Every spell has its own picture; the guardian animal has one picture for each animal. */
    private val pictures = (CanonicalSpell62.records.map { spellSlug(it.spell.name) } - PatronusAnimal.SPELL).toSet() +
        PatronusAnimal.entries.map { PatronusAnimal.artwork(PatronusAnimal.SPELL, it) }

    @Test
    fun everySpellHasItsOwnSceneAndItFillsTheCard() {
        assertEquals(CanonicalSpell62.records.size - 1 + PatronusAnimal.entries.size, pictures.size)
        assertEquals(pictures, assets.list("spell_scenes").orEmpty().map { it.removeSuffix(".webp") }.toSet())
        pictures.forEach { name ->
            val scene = requireNotNull(assets.open("spell_scenes/$name.webp").use(BitmapFactory::decodeStream)) { name }
            assertEquals(name, .8f, scene.width / scene.height.toFloat(), .01f)
            assertTrue(name, scene.width >= 600)
            scene.recycle()
        }
    }

    @Test
    fun everySceneHasItsFilmExceptTheRecordedOne() {
        assertEquals(pictures - SpellFilms.RECORDED, assets.list("spell_films").orEmpty().map { it.removeSuffix(".mp4") }.toSet())
        (pictures - SpellFilms.RECORDED).forEach { name ->
            val reader = MediaMetadataRetriever()
            try {
                assets.openFd(SpellFilms.asset(name)).use { reader.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                val length = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                assertTrue("$name $length", length in 3_000..6_000)
            } finally { reader.release() }
        }
    }

    @Test
    fun theFilmsOfTheEarlierVersionLeaveThePhone() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val films = File(context.cacheDir, "spell_films").apply { deleteRecursively() }
        val earlier = File(films, "1/old.mp4").apply { parentFile!!.mkdirs(); writeText("old") }
        val film = requireNotNull(SpellFilms(context).resolve("protego"))
        assertTrue(film.file.length() > 0)
        assertFalse(earlier.parentFile!!.exists())
        assertEquals(listOf(film.file.parentFile), films.listFiles()!!.toList())
    }

    @Test
    fun theNameOfTheSpellLeadsToItsScene() {
        assertEquals("petrificus_totalus", spellSlug("Petrificus Totalus"))
        assertEquals("expecto_patronum_cervo", PatronusAnimal.artwork(PatronusAnimal.SPELL, null))
        assertEquals("lumos", PatronusAnimal.artwork("lumos", PatronusAnimal.OTTER))
    }

    /** A slow film never silences the voice, and the voice never throws the film away. */
    @Test fun aLateFilmStillPlaysAfterTheVoice() {
        val heard = mutableListOf<String>()
        fun gate(audio: Boolean = true) = SpellAvStartGate(audio).also { heard.clear() }
        gate().run { audioReady { heard += "voice" }; assertTrue(heard.isEmpty()); videoReady { heard += "film" } }
        assertEquals(listOf("film", "voice"), heard)
        gate().run { audioReady { heard += "voice" }; audioFirst(); assertEquals(listOf("voice"), heard); videoReady { heard += "film" } }
        assertEquals(listOf("voice", "film"), heard)
        gate().run { audioReady { heard += "voice" }; audioFirst(); cancel(); videoReady { heard += "film" } }
        assertEquals(listOf("voice"), heard)
        gate().run { audioReady { heard += "voice" }; withoutVideo() }
        assertEquals(listOf("voice"), heard)
    }
}
