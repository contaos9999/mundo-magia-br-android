package br.com.mundomagia.app
import br.com.mundomagia.domain.PersonalSpell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.catch

object PersonalCatalogueSource{
    fun observe(db:LocalDatabase,profileId:String?,enabled:Boolean):Flow<List<PersonalSpell>?> =
        flow<List<PersonalSpell>?>{
            if(!enabled||profileId==null){emit(emptyList());return@flow}
            db.dao().observePersonalSpells(profileId).collect{rows->
                emit(if(PersonalSpellStore.validRows(rows))rows.map(PersonalSpellStore::checked) else null)
            }
        }.catch{error->
            if(error is CancellationException)throw error
            emit(null)
        }
}
