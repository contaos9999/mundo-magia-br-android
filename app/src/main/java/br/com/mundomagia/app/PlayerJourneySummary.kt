package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException

@Composable internal fun PlayerJourneySummary(db:LocalDatabase,profileId:String,attempts:Int,successes:Int,favorites:Int,onResume:(()->Unit)?){
    var facts by remember(profileId){mutableStateOf<CompanionFacts?>(null)}
    var spells by remember(profileId){mutableStateOf<Int?>(null)}
    var failed by remember(profileId){mutableStateOf(false)}
    LaunchedEffect(db,profileId){
        try{db.dao().companionFacts(profileId).collect{facts=it}}
        catch(e:CancellationException){throw e}catch(_:Exception){facts=null;failed=true}
    }
    LaunchedEffect(db,profileId){
        try{db.dao().observePersonalSpells(profileId).collect{spells=it.size}}
        catch(e:CancellationException){throw e}catch(_:Exception){spells=null;failed=true}
    }
    MMBRSectionCard("Minha jornada"){
        val f=facts
        if(f==null||spells==null){MagicGuidance(if(failed)"Progresso indisponível. Seus dados foram preservados." else "Carregando progresso do perfil.")}
        else {
            val reward=CompanionRewards.evaluate(f)
            val earned=(reward.medals+reward.archivedMedals).distinctBy{it.id}.size
            Text("Aurora · Nível ${reward.level} · ${reward.stage}",style=MaterialTheme.typography.titleMedium)
            val items=listOf("Medalhas" to "$earned/${CompanionRewards.catalog.size}",
                "Lições" to "${f.completedLessons}/${SchoolBook.allLessons.size}",
                "Aventuras" to "${f.completedAdventures}/${AdventureBook.stories.size}",
                "Jogos" to "${f.completedGames}/${MiniGameKind.entries.size}",
                "Treinos aceitos" to "$successes/$attempts", "Favoritos" to favorites.toString(),
                "Meus feitiços" to spells.toString())
            MMBROptionGrid(items){(label,value)->Text(value,style=MaterialTheme.typography.titleLarge);Text(label)}
            if(onResume!=null)Button(onClick=onResume,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text("Continuar aventura")}
        }
    }
}
