package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmbeddedMatterSdkTest {
    @Test fun nativeControllerLibraryLoadsInsideMundoMagia(){
        // Throws on missing ABI, broken JNI registration or class dependency.
        EmbeddedMatterSdkProbe.load()
    }
}
