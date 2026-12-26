package br.com.mundomagia.app

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.V3kAudioCatalogue
import br.com.mundomagia.domain.V3kAudioKind
import br.com.mundomagia.domain.V3nSpellVideoCatalogue
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Read-only package/decoder checks; no player, audio focus, profile or physical command. */
class V3SReadOnlyMediaTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun <T> withAsset(path: String, expectedSha: String? = null, expectedSize: Long? = null, block:(File)->T):T {
        val file = File.createTempFile("mmbr_v3s_probe_", "." + path.substringAfterLast('.'), context.cacheDir)
        try {
            val sha = MessageDigest.getInstance("SHA-256")
            var size = 0L
            context.assets.open(path).use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        require(n > 0)
                        size += n
                        require(size <= 32L * 1024 * 1024)
                        sha.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            assertTrue(path, size > 0)
            if (expectedSize != null) assertEquals(path, expectedSize, size)
            if (expectedSha != null) assertEquals(path, expectedSha, sha.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
            return block(file)
        } finally { file.delete() }
    }

    private fun metadata(file:File, video:Boolean, duration:LongRange?):Long {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            assertTrue("duration missing", ms > 0)
            if (duration != null) assertTrue("duration $ms out of range $duration", ms in duration)
            val track = if(video) MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO else MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
            assertEquals("track missing", "yes", r.extractMetadata(track))
            if(video) {
                val frame = r.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                assertNotNull("video frame decoder", frame)
                frame?.recycle()
            }
            return ms
        } finally { r.release() }
    }

    /** Decode until first nonempty PCM output; never send samples to an audio device. */
    private fun firstPcm(file:File) {
        val ex = MediaExtractor()
        var codec:MediaCodec? = null
        try {
            ex.setDataSource(file.absolutePath)
            val track=(0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("audio track missing")
            ex.selectTrack(track)
            val format=ex.getTrackFormat(track)
            val c=MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
            codec=c
            c.configure(format,null,null,0)
            c.start()
            val info=MediaCodec.BufferInfo()
            var inputDone=false
            val limit=SystemClock.elapsedRealtime()+8000L
            while(SystemClock.elapsedRealtime()<limit){
                if(!inputDone){
                    val index=c.dequeueInputBuffer(10000L)
                    if(index>=0){
                        val b=checkNotNull(c.getInputBuffer(index)); b.clear()
                        val n=ex.readSampleData(b,0)
                        if(n<0){
                            c.queueInputBuffer(index,0,0,0L,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone=true
                        }else{
                            c.queueInputBuffer(index,0,n,ex.sampleTime.coerceAtLeast(0L),0)
                            ex.advance()
                        }
                    }
                }
                val index=c.dequeueOutputBuffer(info,10000L)
                if(index>=0){
                    val decoded=info.size>0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    val eos=(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    c.releaseOutputBuffer(index,false)
                    if(decoded)return
                    if(eos)break
                }
            }
            error("no PCM output before end/timeout")
        } finally {
            try{codec?.stop()}catch(_:Exception){}
            try{codec?.release()}catch(_:Exception){}
            ex.release()
        }
    }

    /** The public APK carries no private media. A partial set still runs and fails. */
    private fun assumeBundled(paths:List<String>){
        assumeTrue("private media not bundled",paths.any{runCatching{context.assets.open(it).close()}.isSuccess})
    }

    private fun checkAll(label:String, paths:List<String>, verify:(String)->Unit){
        val failures=mutableListOf<String>()
        var passed=0
        for(path in paths){
            try { verify(path);passed++ }
            catch(e:Exception){failures.add("$path: ${e.javaClass.simpleName}: ${e.message?.take(160)}")}
            catch(e:AssertionError){failures.add("$path: ${e.message?.take(160)}")}
        }
        println("MMBR_MEDIA_$label PASS=$passed TOTAL=${paths.size} FAIL=${failures.size}")
        assertTrue(failures.joinToString("\n"),failures.isEmpty())
    }

    @Test fun all92MastersMatchAndDecode(){
        val entries=V3kAudioCatalogue.entries
        assertEquals(92,entries.size)
        val byPath=entries.associateBy{it.asset}
        assertEquals(92,byPath.size)
        assumeBundled(entries.map{it.asset})
        checkAll("MASTERS",entries.map{it.asset}){path->
            val e=byPath.getValue(path)
            val durations=when(e.kind){
                V3kAudioKind.SIMULATOR -> 300L..1600L
                V3kAudioKind.HOUSE -> 100L..5000L
                else -> 100L..10000L
            }
            withAsset(path,e.sha256){f->metadata(f,false,durations);firstPcm(f)}
        }
    }

    @Test fun all62VideosMatchAndDecodeFirstFrame(){
        val entries=V3nSpellVideoCatalogue.entries
        assertEquals(62,entries.size)
        val byPath=entries.associateBy{it.asset}
        assertEquals(62,byPath.size)
        assumeBundled(entries.map{it.asset})
        checkAll("VIDEO",entries.map{it.asset}){path->
            val e=byPath.getValue(path)
            withAsset(path,e.sha256,e.bytes){f->metadata(f,true,null)}
        }
    }

    @Test fun all275NarrationsDecode(){
        assumeBundled(listOf("narration/inventory.txt"))
        val ids=context.assets.open("narration/inventory.txt").bufferedReader().use{it.readLines()}
        assertEquals(275,ids.size)
        assertEquals(275,ids.distinct().size)
        assertTrue(ids.all{it.matches(Regex("[0-9a-f]{64}"))})
        checkAll("NARRATIONS",ids.map{"narration/$it.ogg"}){path->
            withAsset(path){f->metadata(f,false,null);firstPcm(f)}
        }
    }
}
