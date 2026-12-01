package br.com.mundomagia.app

import androidx.room.withTransaction
import br.com.mundomagia.domain.*
import java.util.UUID

/** Room is authoritative. Legacy DataStore is read only once for a profile lacking a row.
 * The read is outside Room; an existing row always wins, including concurrent restore.
 */
internal class ProfilePracticeRepository(private val db:LocalDatabase,private val legacy:ProfilePracticeStore){
    suspend fun read(id:String):ProfilePracticePreferences{
        db.dao().practicePreferences(id)?.let{return checked(it)}
        val value=legacy.read(id)
        return db.withTransaction{
            val dao=db.dao()
            require(dao.profiles().any{it.id==id})
            dao.importPracticePreferences(row(id,value))
            checked(checkNotNull(dao.practicePreferences(id)))
        }
    }
    suspend fun save(id:String,value:ProfilePracticePreferences){
        read(id)
        db.withTransaction{
            checked(checkNotNull(db.dao().practicePreferences(id)))
            db.dao().savePracticePreferences(row(id,value))
        }
    }
    suspend fun migrateAll(){for(profile in db.dao().profiles())read(profile.id)}
    companion object{
        fun checked(row:ProfilePracticeRow):ProfilePracticePreferences{
            require(UUID.fromString(row.profileId).toString()==row.profileId)
            return ProfilePracticeSchema.decode(row.version,row.modality,row.sensitivity)
        }
        fun row(id:String,value:ProfilePracticePreferences)=ProfilePracticeRow(id,ProfilePracticeSchema.VERSION,value.modality.name,value.sensitivity.name).also{checked(it)}
    }
}
