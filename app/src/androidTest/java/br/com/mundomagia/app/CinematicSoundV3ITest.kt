package br.com.mundomagia.app

import android.media.MediaMetadataRetriever
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.CinematicGestureSound
import br.com.mundomagia.domain.LabGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CinematicSoundV3ITest {
    @Test fun allSixClipsArePackagedAndDecodableOffline(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val paths=LabGesture.entries.map(CinematicGestureSound::asset)
        assertEquals(6,paths.toSet().size)
        for(path in paths){
            val reader=MediaMetadataRetriever()
            try{
                context.assets.openFd(path).use{fd->
                    assertTrue(fd.length>1000)
                    reader.setDataSource(fd.fileDescriptor,fd.startOffset,fd.length)
                    val duration=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L
                    assertTrue(path,duration in 300L..1600L)
                }
            }finally{reader.release()}
        }
    }
}
