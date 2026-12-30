package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*

/** Static, reduced-motion compatible local sigil, not an authorization or an effect on a device.
 * The unique ordered sequence plus canonical label differentiates variants without color alone. */
@Composable internal fun CanonicalSpellVisualFeedback(id:String){
    val record=CanonicalSpell62.find(id)?:return
    val policy=CanonicalSpellPolicy.find(id)?:return
    Column(Modifier.fillMaxWidth().testTag("canonical-feedback-"+id)){
        MMBRSectionCard("Resultado do reconhecimento") { Text("Identificação virtual: "+record.spell.name,style=MaterialTheme.typography.titleMedium) }
        MagicGuidance(policy.visualFeedback)
        if(policy.restrictedFiction){
            MagicGuidance("Este feitiço é só da história.",details="Somente identificação e estudo fictício. Nenhum efeito perigoso ou residencial.")
            return@Column
        }
        SpellGestureSymbol(record.steps,Modifier.fillMaxWidth().height(116.dp).semantics{
            contentDescription="Selo virtual de "+record.spell.name+": "+record.steps.joinToString(" → "){it.ptName()}
        })
    }
}
