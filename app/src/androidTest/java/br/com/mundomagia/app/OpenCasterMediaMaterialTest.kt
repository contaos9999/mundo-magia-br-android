package br.com.mundomagia.app

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.OpenCasterMediaPack
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

/** Private material proof. Hash/CRC every entry; Android metadata on every routed file;
 * representative actual frame/audio-progress samples by category and MIME.
 * Not a second full decoding campaign, acoustic proof, or proof of all UI flows. */
@RunWith(AndroidJUnit4::class)
class OpenCasterMediaMaterialTest {
    @Test fun importAuthenticatedPackOfflineAndInspectEveryRoutedMedia() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Private laboratory only", args.getString("mmbrOpenCasterMedia") == "true")
        val context = runner.targetContext
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        assertNull("Dedicated offline emulator required", connectivity.activeNetwork)
        val expected = checkNotNull(args.getString("mmbrOpenCasterArchiveSha"))
        val count = checkNotNull(args.getString("mmbrOpenCasterExpectedMedia")?.toIntOrNull())
        assertTrue(expected.matches(Regex("[0-9a-f]{64}")) && count in 1..4095)
        val archive = File(context.filesDir, "mmbr-opencaster-test.zip")
        assertTrue("Private archive unavailable", archive.isFile)
        val root = Files.createTempDirectory(context.noBackupFilesDir.toPath(), "opencaster-material-").toFile()
        try {
            val pack = OpenCasterMediaPack(root)
            val start = SystemClock.elapsedRealtime()
            val installed = archive.inputStream().use { pack.install(it) }
            val elapsed = SystemClock.elapsedRealtime() - start
            assertEquals(expected, installed.archiveSha256)
            assertEquals(count, installed.media.size)
            val reopened = checkNotNull(OpenCasterMediaPack(root).installed())
            assertEquals(installed.archiveSha256, reopened.archiveSha256)
            assertEquals(installed.entries, reopened.entries)
            assertEquals(installed.media.toSet(), reopened.media.toSet())
            val samples = linkedMapOf<Pair<OpenCasterMediaPack.Kind, String>, OpenCasterMediaPack.Media>()
            var inspected = 0
            for (item in installed.media) {
                assertNull("Offline condition changed", connectivity.activeNetwork)
                val mime = inspect(item)
                samples.putIfAbsent(item.kind to mime, item)
                inspected++
            }
            var videoSamples = 0
            var audioSamples = 0
            for (item in samples.values) {
                assertNull("Offline condition changed", connectivity.activeNetwork)
                if (item.file.extension == "mp4") {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(item.file.absolutePath)
                        val frame = checkNotNull(retriever.getFrameAtTime(-1L))
                        try { assertTrue(frame.width > 0 && frame.height > 0) }
                        finally { frame.recycle() }
                    } finally { retriever.release() }
                    videoSamples++
                } else {
                    val player = MediaPlayer()
                    try {
                        player.setDataSource(item.file.absolutePath)
                        player.setVolume(0f, 0f)
                        player.prepare()
                        assertTrue(player.duration > 0)
                        player.start()
                        val until = SystemClock.elapsedRealtime() + 5000L
                        var advanced = false
                        while (SystemClock.elapsedRealtime() < until) {
                            if (player.currentPosition > 0) { advanced = true; break }
                            Thread.sleep(10)
                        }
                        assertTrue("Android player did not advance a representative audio sample", advanced)
                    } finally { player.release() }
                    audioSamples++
                }
            }
            assertEquals(count, inspected)
            assertTrue(videoSamples > 0 && audioSamples > 0)
            android.util.Log.i("MMBR_OPENCASTER_PRIVATE", "archive_sha256=" + installed.archiveSha256 +
                " entries=" + installed.entries + " media=" + installed.media.size +
                " metadata=" + inspected + " video_samples=" + videoSamples +
                " audio_samples=" + audioSamples + " elapsed_ms=" + elapsed)
        } finally {
            root.deleteRecursively()
            archive.delete()
        }
    }

    private fun inspect(item: OpenCasterMediaPack.Media): String {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(item.file.absolutePath)
            val prefix = if (item.file.extension == "mp4") "video/" else "audio/"
            val tracks = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
            val format = checkNotNull(tracks.firstOrNull {
                it.getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true
            }) { "Required Android media track missing" }
            if (format.containsKey(MediaFormat.KEY_DURATION))
                assertTrue(format.getLong(MediaFormat.KEY_DURATION) > 0)
            return checkNotNull(format.getString(MediaFormat.KEY_MIME))
        } finally { extractor.release() }
    }
}
