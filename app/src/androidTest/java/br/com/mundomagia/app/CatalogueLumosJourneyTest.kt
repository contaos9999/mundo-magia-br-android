package br.com.mundomagia.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CatalogueLumosJourneyTest {
    @get:Rule val compose=createComposeRule()
    @Test fun lumosGuidePersistsOneRecognizedAttemptAndNeverCreditsButtonChoiceOrReplay(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        val first=ProfileRow(UUID.randomUUID().toString(),"Aprendiz","RIGHT")
        val second=ProfileRow(UUID.randomUUID().toString(),"Outro","LEFT")
        val name="rnf-phase04-guide-"+UUID.randomUUID()+".db"
        val db=Room.databaseBuilder(context,LocalDatabase::class.java,name).build()
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch=mutableIntStateOf(authority.bindProfile(first.id))
        val speech=LocalSpeechLab(context,authority)
        val journey=GestureGameJourneySupport(compose)
        var completed:CataloguePractice?=null
        var completedId:String?=null
        var completedContext:SecurityContext?=null
        fun stop(){epoch.intValue=authority.revokeAll()}
        fun count()=runBlocking{db.dao().attempts(first.id)}
        fun click(label:String)=compose.onNodeWithText(label).performScrollTo().performClick()
        try{
            runBlocking{db.dao().createProfile(first);db.dao().createProfile(second)}
            compose.setContent{
                MaterialTheme{
                    Column(Modifier.verticalScroll(rememberScrollState())){
                        CataloguePracticePanel(checkNotNull(SpellBook.byId("lumos")),first.id,speech,epoch.intValue,::stop,.85,authority){practice,id,security->
                            completed=practice;completedId=id;completedContext=security
                            ProfileSnapshots.recordGuideAuthorized(db,practice,id,authority,security)
                        }
                    }
                }
            }
            compose.runOnIdle{speech.applyPreferences(LocalPreferences(sound=false))}
            click("Iniciar prática do feitiço")
            journey.stroke(up=false,description="Área de treino simulado. Gesto cima",requireFocusedWindow=true)
            journey.acknowledge("Traçado não aceito. Repita esta etapa, sem perder as anteriores.")
            assertEquals(0,count())
            journey.stroke(up=true,description="Área de treino simulado. Gesto cima",requireFocusedWindow=true)
            journey.acknowledge("Sequência virtual concluída. Progresso registrado. Nenhum efeito físico.")
            val rows=runBlocking{db.dao().allAttempts()}
            assertEquals(1,rows.size)
            assertEquals(first.id,rows.single().profileId)
            assertEquals(LabGesture.UP.id,rows.single().gestureId)
            assertTrue(rows.single().accepted&&rows.single().simulated)
            assertEquals(0,runBlocking{db.dao().attempts(second.id)})
            val saved=checkNotNull(completed)
            val id=checkNotNull(completedId)
            val security=checkNotNull(completedContext)
            assertFalse(runBlocking{ProfileSnapshots.recordGuideAuthorized(db,saved,id,authority,security)})
            assertFalse(runBlocking{ProfileSnapshots.recordGuideAuthorized(db,saved,UUID.randomUUID().toString(),authority,security)})
            assertEquals(1,count())
            // The previous result dialog has its own window. Wait for the
            // activity to regain focus before changing the input mode.
            journey.awaitActivityFocus()
            val alternative=compose.onNodeWithText("Alternativa por botões (sem reconhecimento)")
            alternative.performScrollTo().assertIsEnabled().performClick().assertIsSelected()
            val start=compose.onNodeWithText("Iniciar prática do feitiço")
            // A successful gesture publishes an optional visual even with sound
            // muted. This isolated panel has no visual host; allow its real
            // 15-second safety timeout to clear before the next practice.
            compose.waitUntil(22000){
                runCatching{compose.onAllNodes(hasText("Iniciar prática do feitiço") and isEnabled()).fetchSemanticsNodes().size==1}.getOrDefault(false)
            }
            start.performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(10000){
                runCatching{compose.onAllNodesWithText("Próxima etapa: cima").fetchSemanticsNodes().isNotEmpty()}.getOrDefault(false)
            }
            compose.onNodeWithText("Próxima etapa: cima").performScrollTo().assertIsDisplayed()
            journey.awaitActivityFocus()
            click("Escolher cima")
            journey.acknowledge("Revisão por botões concluída. Nenhum reconhecimento de gesto nem efeito físico.")
            assertEquals(1,count())
            compose.runOnIdle{stop()}
            assertFalse(runBlocking{ProfileSnapshots.recordGuideAuthorized(db,saved,id,authority,security)})
            assertEquals(1,count())
            val reopened=Room.databaseBuilder(context,LocalDatabase::class.java,name).build()
            try{assertEquals(rows,runBlocking{reopened.dao().allAttempts()})}finally{reopened.close()}
        }finally{
            compose.runOnIdle{speech.close()}
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun explicitAccessibleGuideCompletesAtDoubleFontScaleWithoutAudioOrGestureCredit(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val profile=UUID.randomUUID().toString()
        val db=Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch=mutableIntStateOf(authority.bindProfile(profile))
        val speech=LocalSpeechLab(context,authority)
        fun stop(){epoch.intValue=authority.revokeAll()}
        fun click(label:String)=compose.onNodeWithText(label).performScrollTo().assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        try{
            runBlocking{db.dao().createProfile(ProfileRow(profile,"Aprendiz","LEFT"))}
            compose.setContent{
                val density=LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density,2f)){
                    MaterialTheme{
                        Column(Modifier.verticalScroll(rememberScrollState())){
                            CataloguePracticePanel(checkNotNull(SpellBook.byId("lumos")),profile,speech,epoch.intValue,::stop,.85,authority){practice,id,security->
                                ProfileSnapshots.recordGuideAuthorized(db,practice,id,authority,security)
                            }
                        }
                    }
                }
            }
            compose.runOnIdle{speech.applyPreferences(LocalPreferences(sound=false,reducedMotion=true))}
            compose.onNodeWithText("Ouvir instruções do Aprendiz").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("Alternativa por botões (sem reconhecimento)").performScrollTo().assertHasClickAction().performClick()
            click("Iniciar prática do feitiço")
            compose.onNodeWithText("Próxima etapa: cima").performScrollTo().assertIsDisplayed()
            click("Escolher cima")
            compose.onNodeWithText("Revisão por botões concluída. Nenhum reconhecimento de gesto nem efeito físico.").performScrollTo().assertIsDisplayed()
            assertEquals(0,runBlocking{db.dao().attempts(profile)})
        }finally{compose.runOnIdle{speech.close()};db.close()}
    }
}
