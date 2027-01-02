package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.OpenCasterMediaPack
import br.com.mundomagia.domain.PatronusAnimal
import br.com.mundomagia.domain.V3nSpellVideoCatalogue
import java.io.File

/** The film of each spell happening. Lumos has its own recorded film; the others move the scene of their card. */
internal class SpellFilms(private val context: Context) {
    private val recorded = V3nSpellVideoLibrary(context)

    fun resolve(id: String, animal: PatronusAnimal? = null): OpenCasterMediaPack.Media? =
        if (id == RECORDED) recorded.resolve(id) ?: own(id, animal) else own(id, animal) ?: recorded.resolve(id)

    /** The player needs a file; the copy is renewed when the app is updated, and the one of the earlier version leaves the phone. */
    @Synchronized private fun own(id: String, animal: PatronusAnimal?): OpenCasterMediaPack.Media? = runCatching {
        if (V3nSpellVideoCatalogue.entries.none { it.spellId == id }) return null
        val folder = File(context.cacheDir, "spell_films/" + context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime)
        if (!folder.isDirectory) {
            require(folder.mkdirs())
            folder.parentFile?.listFiles()?.filter { it != folder }?.forEach { it.deleteRecursively() }
        }
        val film = PatronusAnimal.artwork(id, animal)
        val target = File(folder, "$film.mp4")
        if (!target.isFile) {
            val part = File.createTempFile("film_", ".part", folder)
            try {
                context.assets.open(asset(film)).use { input -> part.outputStream().use(input::copyTo) }
                require(part.renameTo(target))
            } finally { part.delete() }
        }
        OpenCasterMediaPack.Media(asset(film), "", target, OpenCasterMediaPack.Kind.SPELL_VIDEO, id)
    }.getOrNull()

    companion object {
        const val RECORDED = "lumos"
        fun asset(film: String) = "spell_films/$film.mp4"
    }
}
