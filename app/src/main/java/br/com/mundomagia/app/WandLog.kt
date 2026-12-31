package br.com.mundomagia.app

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** The last fifty occurrences of the wand connection. Outside backups; no name, address or serial number. */
internal class WandLog(context: Context, name: String = "wand_history.txt") {
    private val file = AtomicFile(File(context.noBackupFilesDir, name))
    private val history = WandHistory(runCatching { file.readFully().decodeToString().lines() }.getOrDefault(emptyList()))
    private val pending = AtomicReference<ByteArray?>(null)
    var events by mutableStateOf(history.events()); private set

    fun add(event: WandEvent) {
        history.add(event)
        events = history.events()
        pending.set(history.encode().joinToString("\n").encodeToByteArray())
        writer.execute {
            // Occurrences in a row are written once, with the latest list.
            val text = pending.getAndSet(null) ?: return@execute
            var out: java.io.FileOutputStream? = null
            try { out = file.startWrite(); out.write(text); file.finishWrite(out) }
            catch (_: java.io.IOException) { out?.let(file::failWrite) }
        }
    }

    private companion object { val writer = Executors.newSingleThreadExecutor { Thread(it, "wand-log").apply { isDaemon = true } } }
}
