package br.com.mundomagia.app

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

/** Targeted journeys using actual panels, Room and real touchscreen injection.
 * The host and database are disposable; no hardware, network or private media. */
class F19AComplementaryJourneyTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    private val gesture=GestureGameJourneySupport(compose)
    private fun click(label:String)=gesture.click(label)
    private fun shown(label:String){
        compose.waitUntil(10000){compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
    }
    private fun waitEnabled(label:String){
        compose.waitUntil(10000){compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().size==1}
    }
    private fun cast(up:Boolean){
        waitEnabled("Responder com gesto na tela")
        click("Responder com gesto na tela")
        gesture.stroke(up)
        click("Finalizar sequência")
    }
    private fun reject(){
        click("Responder com gesto na tela")
        gesture.stroke(true,short=true)
        shown("Movimento recusado. Inicie uma nova tentativa.")
        compose.onNodeWithTag("canonical-feedback-lumos").assertDoesNotExist()
        compose.onNodeWithTag("canonical-feedback-nox").assertDoesNotExist()
    }
    private class Fixture(val db:LocalDatabase,val profile:ProfileRow,val authority:ProtectedSessionAuthority,
        val epoch:androidx.compose.runtime.MutableIntState,val speech:LocalSpeechLab){
        fun stop(){epoch.intValue=authority.revokeAll()}
    }
    private fun fixture(body:(Fixture)->Unit){
        val context=compose.activity.applicationContext
        val db=Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()
        val profile=ProfileRow(UUID.randomUUID().toString(),"Aprendiz F19A","RIGHT")
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch=mutableIntStateOf(authority.bindProfile(profile.id))
        lateinit var speech:LocalSpeechLab
        compose.runOnIdle {
            speech=LocalSpeechLab(context,authority)
            speech.applyPreferences(LocalPreferences(sound=false))
        }
        try{
            runBlocking{db.dao().createProfile(profile)}
            body(Fixture(db,profile,authority,epoch,speech))
        }finally{
            compose.runOnIdle{authority.revokeAll();speech.close()}
            db.close()
        }
    }

    @Test fun virtualBotAutomaticallyPlaysItsOwnTurn()=fixture { f ->
        val vault=ParentPinVault(compose.activity,"f19a-bot-"+f.profile.id)
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){
            VirtualDuelPanel(f.db,f.profile,listOf(f.profile),true,f::stop,f.epoch.intValue,
                compose.activity,vault,f.authority,false)
        }}}
        click("Guardião virtual")
        click("Iniciar duelo")
        shown("Duelo iniciado.")
        shown("Turno de Aprendiz F19A")
        fun attack(){waitEnabled("Ataque mágico virtual");click("Ataque mágico virtual")}
        attack()
        shown("Aprendiz F19A: 80 de vida")
        shown("Guardião virtual: 80 de vida")
        shown("Turno de Aprendiz F19A")
        attack()
        shown("Aprendiz F19A: 60 de vida")
        shown("Guardião virtual: 60 de vida")
        attack()
        shown("Aprendiz F19A: 60 de vida")
        shown("Guardião virtual: 40 de vida (escudo)")
        shown("Turno de Aprendiz F19A")
        // Exactly one user action for each pair of turns; the bot is never tapped.
        attack()
        shown("Aprendiz F19A: 40 de vida")
        shown("Guardião virtual: 32 de vida")
        attack()
        shown("Guardião virtual: 22 de vida")
        shown("Aprendiz F19A: 40 de vida")
        attack()
        shown("Guardião virtual: 2 de vida")
        shown("Aprendiz F19A: 20 de vida")
        attack()
        shown("Aprendiz F19A venceu")
        shown("Aprendiz F19A: 3 pontos")
        val row=runBlocking{f.db.dao().allDuels().single()}
        assertEquals(f.profile.id,row.firstId)
        assertEquals("virtual-bot",row.secondId)
        assertEquals("FIRST_WINS",row.outcome)
        assertTrue(row.confirmedLocally)
        assertEquals(listOf(f.profile.id to 3),runBlocking{DuelResultStore.rankings(f.db).confirmed})
        compose.onNodeWithText("Ataque mágico virtual").assertDoesNotExist()
    }

    private fun mini(f:Fixture){
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){
            MiniGamesPanel(f.db,f.profile,f.speech,f.epoch.intValue,f::stop,.85,true,f.authority)
        }}}
        shown("Progresso local carregado.")
    }
    private fun rounds(f:Fixture,kind:MiniGameKind)=runBlocking{
        f.db.dao().miniGames(f.profile.id).singleOrNull{it.kind==kind.name}?.rounds?:0
    }
    private fun pauseResumeAfterRejection(f:Fixture,kind:MiniGameKind){
        reject()
        assertEquals(0,rounds(f,kind))
        click("Responder com gesto na tela")
        gesture.stroke(true)
        click("Pausar")
        shown("Pausa salva.")
        compose.onNodeWithText("Finalizar sequência").assertDoesNotExist()
        compose.onNodeWithText("Responder com gesto na tela").assertIsNotEnabled()
        val saved=runBlocking{f.db.dao().miniGames(f.profile.id).single{it.kind==kind.name}}
        assertTrue(saved.paused);assertEquals(0,saved.rounds)
        click("Retomar")
        shown("Desafio retomado.")
        assertFalse(runBlocking{f.db.dao().miniGames(f.profile.id).single{it.kind==kind.name}}.paused)
    }
    @Test fun memoryChallengeResumesAfterGestureRejection()=fixture { f ->
        mini(f)
        shown("Memorize: Lumos · Nox")
        click("Ocultar sequência e jogar")
        pauseResumeAfterRejection(f,MiniGameKind.MEMORY)
        cast(true)
        shown("Resposta aceita.")
        compose.onNodeWithTag("canonical-feedback-lumos").performScrollTo().assertIsDisplayed()
        assertEquals(0,rounds(f,MiniGameKind.MEMORY))
        cast(false)
        shown("Rodadas concluídas: 1/3")
        assertEquals(1,rounds(f,MiniGameKind.MEMORY))
    }
    @Test fun masterChallengeResumesAfterGestureRejection()=fixture { f ->
        // Valid prerequisites are fixtures, not credited as newly executed tests.
        runBlocking{
            f.db.dao().saveMiniGame(MiniGameProgressRow(f.profile.id,"MEMORY",3,false))
            f.db.dao().saveMiniGame(MiniGameProgressRow(f.profile.id,"SPELL_QUIZ",3,false))
        }
        mini(f)
        click("Desafio mestre")
        shown("Qual feitiço apaga a luz da varinha?")
        pauseResumeAfterRejection(f,MiniGameKind.MASTER_QUIZ)
        cast(true)
        shown("Tente novamente; nenhum ponto retirado.")
        compose.onNodeWithTag("canonical-feedback-lumos").performScrollTo().assertIsDisplayed()
        assertEquals(0,rounds(f,MiniGameKind.MASTER_QUIZ))
        cast(false)
        shown("Rodadas concluídas: 1/3")
        assertEquals(1,rounds(f,MiniGameKind.MASTER_QUIZ))
        assertEquals(3,rounds(f,MiniGameKind.MEMORY))
        assertEquals(3,rounds(f,MiniGameKind.SPELL_QUIZ))
    }
    @Test fun adventureGestureAdvancesOnlyTheSelectedNarratedBranch()=fixture { f ->
        val story=checkNotNull(AdventureBook.stories.find{it.id=="observatory"})
        val revision=mutableIntStateOf(0)
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){
            key(revision.intValue){
                AdditionalAdventurePanel(f.db,f.profile,f.speech,f::stop,f.epoch.intValue,.85,true,f.authority,story.id)
            }
        }}}
        fun node(id:String){
            val n=checkNotNull(story.node(id))
            shown(n.text)
            val text=checkNotNull(NarrationContent.texts()["adventure:"+story.id+":"+id])
            assertEquals(n.text,text)
            assertEquals(NarrationContent.key(n.text),NarrationContent.key(text))
            compose.onNodeWithText("Ouvir narração local").assertIsNotEnabled()
        }
        node("start")
        click("Escada")
        node("stairs")
        reject()
        assertEquals("stairs",runBlocking{f.db.dao().adventure(f.profile.id,story.id)}?.node)
        cast(false)
        shown("Escolha a luz fictícia.")
        assertEquals("stairs",runBlocking{f.db.dao().adventure(f.profile.id,story.id)}?.node)
        cast(true)
        node("star")
        assertEquals("star",runBlocking{f.db.dao().adventure(f.profile.id,story.id)}?.node)
        compose.runOnIdle{f.stop();revision.intValue++}
        node("star")
        compose.onNodeWithText(checkNotNull(story.node("garden")).text).assertDoesNotExist()
    }
}
