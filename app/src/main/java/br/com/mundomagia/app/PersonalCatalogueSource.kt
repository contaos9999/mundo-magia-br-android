package br.com.mundomagia.app
import br.com.mundomagia.domain.PersonalSpell
import br.com.mundomagia.domain.PersonalSpellRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.catch

object PersonalCatalogueSource{
    /** Same fail-closed projection for observation, edit, and last-moment residential revalidation. */
    internal fun project(rows:List<PersonalSpellRow>,profileId:String,activeOnly:Boolean=true):List<PersonalSpell>? {
        if(rows.any{it.profileId!=profileId}||!PersonalSpellStore.validRows(rows))return null
        val all=rows.map(PersonalSpellStore::checked)
        return if(activeOnly)all.filter{PersonalSpellRules.valid(it,all)}else all
    }
    internal suspend fun current(db:LocalDatabase,profileId:String):List<PersonalSpell>? =
        try{project(db.dao().personalSpells(profileId),profileId)}
        catch(e:CancellationException){throw e}catch(_:Exception){null}
    fun observe(db:LocalDatabase,profileId:String?,enabled:Boolean,activeOnly:Boolean=true):Flow<List<PersonalSpell>?> =
        flow<List<PersonalSpell>?>{
            if(!enabled||profileId==null){emit(emptyList());return@flow}
            db.dao().observePersonalSpells(profileId).collect{rows->
                emit(project(rows,profileId,activeOnly))
            }
        }.catch{error->
            if(error is CancellationException)throw error
            emit(null)
        }
}
