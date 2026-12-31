package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

@Composable fun PersonalCataloguePanel(db:LocalDatabase,profile:ProfileRow?,query:String,show:Boolean){
    var enabled by remember(profile?.id){mutableStateOf(true)}
    var provided by remember(profile?.id){mutableStateOf<List<PersonalSpell>?>(null)}
    // Still reading is not a failure: say nothing until the first answer arrives.
    var answered by remember(profile?.id){mutableStateOf(false)}
    LaunchedEffect(db,profile?.id,enabled){
        provided=null;answered=false
        PersonalCatalogueSource.observe(db,profile?.id,enabled).collect{provided=it;answered=true}
    }
    if(profile==null||!show)return
    AccessibleSectionTitle("Seus feitiços")
    FilterChip(selected=enabled,onClick={enabled=!enabled},label={Text("Incluir feitiços pessoais")}, shape = MMBRControlShape, colors = mmbrChoiceColors())
    val result=PersonalCatalogue.compose(enabled,profile.id,query,provided)
    if(!enabled){Text("Seus feitiços estão guardados.");return}
    if(!answered)return
    if(!result.available){MagicGuidance("Não consegui abrir os seus feitiços. O livro continua aqui.",details="Catálogo pessoal indisponível; livro original permanece acessível.");return}
    if(result.entries.isEmpty())MagicGuidance(if(query.isBlank())"Os feitiços que você criar aparecem aqui." else "Nenhum feitiço seu tem esse nome.")
    MMBROptionGrid(result.entries.toList()) { item ->
        Text(item.name,style=MaterialTheme.typography.titleMedium)
        MagicGuidance("Sequência: "+item.first.ptName()+" e "+item.second.ptName()+". Treino virtual, sem efeito físico.")
    }
}
