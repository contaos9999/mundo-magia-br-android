package br.com.mundomagia.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CanonicalSpellVisualFeedbackTest {
    @get:Rule val compose=createComposeRule()
    @Test fun everyCanonicalIdHasItsOwnAccessibleFeedbackAndRestrictedSpellsOnlyIdentify(){
        val selected=mutableStateOf("lumos")
        compose.setContent{MaterialTheme{CanonicalSpellVisualFeedback(selected.value)}}
        for(record in CanonicalSpell62.records){
            val id=record.spell.id
            compose.runOnIdle{selected.value=id}
            compose.onNodeWithTag("canonical-feedback-"+id).assertExists()
            compose.onNodeWithText("Identificação virtual: "+record.spell.name).assertExists()
            if(CanonicalSpellPolicy.find(id)!!.restrictedFiction){
                compose.onNodeWithText("Este feitiço é só da história.").assertExists()
                compose.onNodeWithContentDescription("Selo virtual de ",substring=true).assertDoesNotExist()
            }
            else compose.onNodeWithContentDescription("Selo virtual de "+record.spell.name+": "+record.steps.joinToString(" → "){it.ptName()}).assertExists()
        }
        // The complete restriction stays one touch away for the adult.
        val restricted=CanonicalSpell62.records.first{CanonicalSpellPolicy.find(it.spell.id)!!.restrictedFiction}.spell.id
        compose.runOnIdle{selected.value="lumos"}
        compose.runOnIdle{selected.value=restricted}
        compose.onNodeWithText("Para o responsável",substring=true).performClick()
        compose.onNodeWithText("Somente identificação e estudo fictício. Nenhum efeito perigoso ou residencial.").assertExists()
        compose.runOnIdle{selected.value="avis"}
        compose.onNodeWithTag("canonical-feedback-avis").assertDoesNotExist()
    }
}
