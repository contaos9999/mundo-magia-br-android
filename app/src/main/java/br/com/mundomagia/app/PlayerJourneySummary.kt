package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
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
            val items=listOf(
                Triple(AdventurePicture.MEDAL,"Medalhas","$earned/${CompanionRewards.catalog.size}"),
                Triple(AdventurePicture.BOOKS,"Lições","${f.completedLessons}/${SchoolBook.allLessons.size}"),
                Triple(AdventurePicture.MAP,"Aventuras","${f.completedAdventures}/${AdventureBook.stories.size}"),
                Triple(AdventurePicture.HOURGLASS,"Jogos","${f.completedGames}/${MiniGameKind.entries.size}"),
                Triple(AdventurePicture.WANDS,"Treinos certos","$successes/$attempts"),
                Triple(AdventurePicture.STAR,"Favoritos",favorites.toString()),
                Triple(AdventurePicture.OPENBOOK,"Meus feitiços",spells.toString()))
            MMBROptionGrid(items){(picture,label,value)->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants=true){},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    PictureTile(picture,Modifier.size(46.dp))
                    Column(Modifier.weight(1f)){Text(value,style=MaterialTheme.typography.titleLarge,color=Color(0xFFFFD27E));Text(label,style=MaterialTheme.typography.bodyMedium)}
                }
            }
            if(onResume!=null)Button(onClick=onResume,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text("Continuar aventura")}
        }
    }
}
