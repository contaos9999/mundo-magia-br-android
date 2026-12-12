package br.com.mundomagia.app

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EssentialContractMaterialTest{
    @get:Rule val compose=createComposeRule()
    @Test fun realAccessibleCatalogueConsumerRejectsMissingAndUnsupportedPresentation(){
        var delivery by mutableStateOf<AccessibleUI?>(null)
        compose.setContent{MaterialTheme(colorScheme=essentialColorScheme()){
            Column{AccessibleCatalogueContent(delivery){minimum->
                Button(onClick={},modifier=Modifier.heightIn(min=minimum)){Text("Praticar Lumos")}
            }}
        }}
        for(bad in listOf(null,AccessibleUI(schemaVersion=0),AccessibleUI(schemaVersion=-1),
            AccessibleUI(schemaVersion=2),AccessibleUI(minimumTargetDp=40),AccessibleUI(headings=false))){
            compose.runOnIdle{delivery=bad}
            compose.onNodeWithText("Catálogo acessível indisponível ou incompatível.").assertIsDisplayed()
            compose.onNodeWithText("Praticar Lumos").assertDoesNotExist()
        }
        compose.runOnIdle{delivery=AccessibleUI()}
        compose.onNodeWithText("Praticar Lumos").assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertHasClickAction()
    }
    @Test fun speechConsumerRejectsUnavailableAndIncompatiblePromptBeforePlayback(){
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val authority=ProtectedSessionAuthority{1000L}.apply{bindProfile("p")}
        val security=authority.securityContext()
        val spell=checkNotNull(SpellBook.byId("lumos"))
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync{
            val speech=LocalSpeechLab(ctx,authority)
            try{
                speech.applyPreferences(LocalPreferences(sound=true))
                for(current in listOf(NarrationContent.spellPrompt(spell),NarrationContent.guidePrompt(spell))){
                    for(bad in listOf(null,current.copy(schemaVersion=0),current.copy(schemaVersion=2),
                        current.copy(text="Incorreto"),current.copy(contentId="unknown:lumos"))){
                        speech.speakPromptAuthorized(bad,security)
                        assertFalse(speech.speaking);assertTrue(speech.acquisitionIdle())
                        assertEquals("Conteúdo de narração indisponível ou incompatível.",speech.status)
                    }
                    speech.applyPreferences(LocalPreferences(sound=false))
                    speech.speakPromptAuthorized(current,security)
                    assertEquals("Narração desativada. Consulte o texto.",speech.status)
                    assertTrue(speech.acquisitionIdle())
                    speech.applyPreferences(LocalPreferences(sound=true))
                }
            }finally{speech.close()}
        }
    }
    @Test fun realTrainingAndBackupConsumersRejectProfileContextBeforeMutation()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val from=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val to=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val id=UUID.randomUUID().toString()
        val pass="senha longa para teste".toCharArray()
        val authority=ProtectedSessionAuthority{2000L}.apply{bindProfile(id)}
        val security=authority.securityContext()
        try{
            from.dao().createProfile(ProfileRow(id,"Aprendiz","LEFT"))
            val delivery=checkNotNull(ProfileSnapshots.context(authority,security))
            val practice=checkNotNull(CataloguePractice.open(CatalogueGuides.deliver("lumos"),"lumos",id,1000,CatalogueInput.TRACE))
            assertEquals(CataloguePracticeResult.COMPLETED,practice.submit(TrajectoryRecognizer.fixture(LabGesture.UP,id,2000),2000,.85))
            val file=checkNotNull(LocalBackup.exportAuthorized(from,pass,authority,security,delivery))
            try{
                for(bad in listOf(null,delivery.copy(schemaVersion=0),delivery.copy(schemaVersion=-1),
                    delivery.copy(schemaVersion=2),delivery.copy(profileId="other"),delivery.copy(profileId=null),
                    delivery.copy(generation=delivery.generation-1))){
                    assertFalse(ProfileSnapshots.recordGuideAuthorized(from,practice,practice.attemptId,authority,security,bad))
                    assertFalse(ProfileSnapshots.recordAuthorized(from,PracticeRow(UUID.randomUUID().toString(),id,LabGesture.UP.id,true,true,1),authority,security,bad))
                    assertEquals(0,from.dao().attempts(id))
                    assertNull(LocalBackup.exportAuthorized(from,pass,authority,security,bad))
                    assertNull(LocalBackup.restoreAuthorized(to,file,pass,authority,security,bad))
                    assertTrue(to.dao().profiles().isEmpty())
                }
                assertTrue(ProfileSnapshots.recordGuideAuthorized(from,practice,practice.attemptId,authority,security,delivery))
                assertEquals(1,from.dao().attempts(id))
                assertFalse(ProfileSnapshots.recordGuideAuthorized(from,practice,practice.attemptId,authority,security,delivery))
                assertEquals(1,LocalBackup.restoreAuthorized(to,file,pass,authority,security,delivery))
                assertEquals(id,to.dao().profiles().single().id)
                authority.revokeAll()
                assertNull(LocalBackup.exportAuthorized(from,pass,authority,security,delivery))
            }finally{file.fill(0)}
        }finally{pass.fill('\u0000');from.close();to.close()}
        Unit
    }
    @Test fun essentialProductionPaletteMeetsContrastForCoreTextAndControls(){
        val c=essentialColorScheme()
        fun contrast(label:String,fg:Color,bg:Color,minimum:Double){
            val a=fg.luminance().toDouble();val b=bg.luminance().toDouble()
            val ratio=(maxOf(a,b)+.05)/(minOf(a,b)+.05)
            println("F05_CONTRAST "+label+" ratio="+ratio+" minimum="+minimum)
            assertTrue(label+" contrast "+ratio,ratio>=minimum)
        }
        contrast("surface",c.onSurface,c.surface,4.5)
        contrast("background",c.onBackground,c.background,4.5)
        contrast("primary button",c.onPrimary,c.primary,4.5)
        contrast("outlined text",c.primary,c.surface,4.5)
        contrast("surface variant",c.onSurfaceVariant,c.surfaceVariant,4.5)
        contrast("secondary container",c.onSecondaryContainer,c.secondaryContainer,4.5)
        contrast("error",c.error,c.surface,4.5)
        contrast("outline",c.outline,c.surface,3.0)
        contrast("trace",c.primary,c.surfaceVariant,3.0)
        contrast("guide stroke",c.onSurfaceVariant.copy(alpha=.6f).compositeOver(c.surfaceVariant),c.surfaceVariant,3.0)
    }
}
