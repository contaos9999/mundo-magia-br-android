package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

@Composable fun PersonalCataloguePanel(db:LocalDatabase,profile:ProfileRow?,query:String,show:Boolean){
    var enabled by remember(profile?.id){mutableStateOf(true)}
    var provided by remember(profile?.id){mutableStateOf<List<PersonalSpell>?>(null)}
    LaunchedEffect(db,profile?.id,enabled){
        provided=null
        PersonalCatalogueSource.observe(db,profile?.id,enabled).collect{provided=it}
    }
    if(profile==null||!show)return
    AccessibleSectionTitle("Catálogo pessoal do perfil")
    FilterChip(selected=enabled,onClick={enabled=!enabled},label={Text("Incluir feitiços pessoais")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    val result=PersonalCatalogue.compose(enabled,profile.id,query,provided)
    if(!enabled){Text("Catálogo pessoal desativado.");return}
    if(!result.available){MagicGuidance("Não consegui abrir os seus feitiços. O livro continua aqui.",details="Catálogo pessoal indisponível; livro original permanece acessível.");return}
    if(result.entries.isEmpty())MagicGuidance("Não achei esse feitiço. Tente outro nome.")
    MMBROptionGrid(result.entries.toList()) { item ->
        Text(item.name,style=MaterialTheme.typography.titleMedium)
        MagicGuidance("Sequência: "+item.first.ptName()+" e "+item.second.ptName()+". Treino virtual, sem efeito físico.")
    }
}
