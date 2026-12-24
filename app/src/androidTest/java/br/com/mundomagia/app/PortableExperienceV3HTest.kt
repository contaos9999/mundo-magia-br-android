package br.com.mundomagia.app

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PortableExperienceV3HTest {
    @Test fun strictRoundTripAndConflictKeepExistingValues() {
        val id=UUID.randomUUID().toString()
        val global=LocalPreferences(sound=true,sensitivity=Sensitivity.STRICT,reducedMotion=true,narrationSound=false,spellSound=true)
        val values=mapOf(
            "global" to PortableExperienceCodec.global(global),
            "active" to id,
            "threshold/$id" to PortableExperienceCodec.threshold(ThresholdModel(1,.91),AdaptiveThreshold.baseline),
            "journey/$id" to AdventureBook.stories.first().id,
            "media/$id" to PortableExperienceCodec.media(OpenCasterMediaPreferences.Value(true,OpenCasterMediaPreferences.PatronusMode.RANDOM)),
            "scenes" to PortableExperienceCodec.scenes(listOf(VirtualScene("Cena",listOf(VirtualAction(VirtualOperation.LIGHT_POWER,1))))),
            "lan/$id" to PortableExperienceCodec.lan(listOf("2:3:3"))
        )
        val bytes=PortableExperienceCodec.encode(values)
        val password="senha de teste isolada".toCharArray()
        try{
            val cipher=BackupCipher.encrypt(bytes,password)
            assertEquals(values,PortableExperienceCodec.decode(BackupCipher.decrypt(cipher,password)))
            assertEquals(global,PortableExperienceCodec.global(values.getValue("global")))
            assertTrue(runCatching{PortableExperienceCodec.validate(values,emptySet())}.isFailure)
            assertTrue(runCatching{PortableExperienceCodec.encode(values+("pin" to "1234"))}.isFailure)
            assertTrue(runCatching{PortableExperienceCodec.merge(emptyMap(),mapOf("global" to PortableExperienceCodec.global(LocalPreferences())),values)}.isFailure)
            assertEquals(values,PortableExperienceCodec.merge(values,emptyMap(),values))
        }finally{password.fill('\u0000');bytes.fill(0)}
    }
    @Test fun portableCommitIsIdempotentAndRejectsRevocationOrConflict() {
        val base=ApplicationProvider.getApplicationContext<Context>()
        val dir=File(base.cacheDir,"v3h-portable-test-"+UUID.randomUUID()).apply{check(mkdirs())}
        val isolated=object:ContextWrapper(base){
            override fun getApplicationContext():Context = this
            override fun getNoBackupFilesDir():File = dir
        }
        val store=PortableExperienceStore(isolated)
        val incoming=mapOf("global" to PortableExperienceCodec.global(LocalPreferences(sound=false)))
        try{
            assertEquals(1,store.importMissing(emptyMap(),incoming,emptySet()){true})
            assertEquals(1,store.importMissing(emptyMap(),incoming,emptySet()){true})
            val snapshot=File(dir,"portable_experience_v1.json").readBytes()
            assertTrue(runCatching{store.importMissing(emptyMap(),mapOf("global" to PortableExperienceCodec.global(LocalPreferences())),emptySet()){true}}.isFailure)
            assertTrue(runCatching{store.importMissing(emptyMap(),mapOf("scenes" to "[]"),emptySet()){false}}.isFailure)
            assertArrayEquals(snapshot,File(dir,"portable_experience_v1.json").readBytes())
            assertEquals(incoming,store.all())
        }finally{dir.deleteRecursively()}
    }
}
