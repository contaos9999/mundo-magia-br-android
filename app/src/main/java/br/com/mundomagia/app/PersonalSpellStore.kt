package br.com.mundomagia.app
import androidx.room.withTransaction
import br.com.mundomagia.domain.*
import java.util.UUID

object PersonalSpellStore{
    fun checked(row:PersonalSpellRow):PersonalSpell{
        require(UUID.fromString(row.id).toString()==row.id&&UUID.fromString(row.profileId).toString()==row.profileId)
        require(PersonalSpellRules.normalized(row.name)==row.normalizedName&&row.name==row.name.trim())
        return PersonalSpell(row.id,row.profileId,row.name,LabGesture.valueOf(row.firstGesture),LabGesture.valueOf(row.secondGesture),PersonalEffect.valueOf(row.effect))
    }
    fun row(spell:PersonalSpell)=PersonalSpellRow(spell.id,spell.profileId,spell.name,checkNotNull(PersonalSpellRules.normalized(spell.name)),spell.first.name,spell.second.name,spell.effect.name)
    fun validRows(rows:List<PersonalSpellRow>):Boolean=runCatching{
        val values=rows.map(::checked)
        values.map{it.id}.distinct().size==values.size&&values.all{PersonalSpellRules.valid(it,values)}
    }.getOrDefault(false)
    suspend fun save(db:LocalDatabase,spell:PersonalSpell,verifiedPin:Boolean,practiceComplete:Boolean):Boolean{
        if(!verifiedPin||!practiceComplete)return false
        return db.withTransaction{
            val dao=db.dao();val rows=dao.personalSpells(spell.profileId)
            if(!validRows(rows)||!PersonalSpellRules.valid(spell,rows.map(::checked)))return@withTransaction false
            val record=row(spell);checked(record);dao.insertPersonalSpell(record);true
        }
    }
}
