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
        values.map{it.id}.distinct().size==values.size&&values.all{PersonalSpellRules.validStored(it,values)}
    }.getOrDefault(false)
    suspend fun enroll(db:LocalDatabase,proof:PersonalEnrollment,profile:String,vault:ParentPinVault,pin:CharArray,now:()->Long,active:()->Boolean):Boolean{
        if (!verify(vault, pin, active) || !proof.consume(now(), profile)) return false
        return persist(db, proof.spell, proof.replaces, active)
    }

    internal suspend fun save(db: LocalDatabase, spell: PersonalSpell, verifiedPin: Boolean, practiceComplete: Boolean): Boolean {
        if (!verifiedPin || !practiceComplete) return false
        return persist(db, spell, null) { true }
    }

    suspend fun revoke(
        db: LocalDatabase,
        expected: PersonalSpell,
        profile: String,
        vault: ParentPinVault,
        pin: CharArray,
        active: () -> Boolean,
    ): Boolean {
        if (!verify(vault, pin, active) || profile != expected.profileId) return false
        return db.withTransaction {
            val dao = db.dao()
            val record = row(expected)
            if (!active() || dao.personalSpells(profile).singleOrNull { it.id == expected.id } != record) {
                return@withTransaction false
            }
            val removed = dao.deletePersonalSpell(record) == 1
            check(active())
            removed
        }
    }

    private suspend fun verify(vault: ParentPinVault, pin: CharArray, active: () -> Boolean): Boolean = try {
        active() && kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vault.verify(pin) } && active()
    } finally {
        pin.fill('\u0000')
    }

    private suspend fun persist(
        db: LocalDatabase,
        spell: PersonalSpell,
        replaces: PersonalSpell?,
        active: () -> Boolean,
    ): Boolean {
        if (!active()) return false
        return db.withTransaction {
            val dao = db.dao()
            val rows = dao.personalSpells(spell.profileId)
            val previous = rows.singleOrNull { it.id == spell.id }
            if (previous != replaces?.let(::row) || !validRows(rows) ||
                !PersonalSpellRules.valid(spell, rows.map(::checked)) || !active()
            ) return@withTransaction false

            val record = row(spell)
            checked(record)
            if (previous == null) dao.insertPersonalSpell(record)
            else check(dao.updatePersonalSpell(record) == 1)
            check(active()) // Roll back if the session was revoked during the write.
            true
        }
    }
}
