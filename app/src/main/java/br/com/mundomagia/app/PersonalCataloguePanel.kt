package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException

@Composable fun PersonalCataloguePanel(db:LocalDatabase,profile:ProfileRow?,query:String,show:Boolean){
    var enabled by remember(profile?.id){mutableStateOf(true)}
    var provided by remember(profile?.id){mutableStateOf<List<PersonalSpell>?>(null)}
    LaunchedEffect(db,profile?.id,enabled){
        provided=null
        if(profile!=null&&enabled)try{
            db.dao().observePersonalSpells(profile.id).collect{rows->
                provided=if(PersonalSpellStore.validRows(rows))rows.map(PersonalSpellStore::checked) else null
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){provided=null}
    }
    if(profile==null||!show)return
    AccessibleSectionTitle("Catálogo pessoal do perfil")
    FilterChip(selected=enabled,onClick={enabled=!enabled},label={Text("Incluir feitiços pessoais")})
    val result=PersonalCatalogue.compose(enabled,profile.id,query,provided)
    if(!enabled){Text("Catálogo pessoal desativado.");return}
    if(!result.available){Text("Catálogo pessoal indisponível; livro original permanece acessível.");return}
    if(result.entries.isEmpty())Text("Nenhum feitiço pessoal para esta busca.")
    for(item in result.entries){
        Text(item.name,style=MaterialTheme.typography.titleMedium)
        Text("Sequência: "+item.first.ptName()+" e "+item.second.ptName()+". Treino virtual, sem efeito físico.")
    }
}
