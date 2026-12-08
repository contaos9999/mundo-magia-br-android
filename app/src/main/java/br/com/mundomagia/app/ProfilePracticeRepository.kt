package br.com.mundomagia.app

import androidx.room.withTransaction
import br.com.mundomagia.domain.*
import java.util.UUID

/** Room is authoritative. Legacy DataStore is read only once for a profile lacking a row.
 * The read is outside Room; an existing row always wins, including concurrent restore.
 */
internal class ProfilePracticeRepository(private val db:LocalDatabase,private val legacy:ProfilePracticeStore){
    suspend fun read(id:String,authorized:()->Boolean={true}):ProfilePracticePreferences{
        check(authorized())
        db.dao().practicePreferences(id)?.let{check(authorized());return checked(it)}
        val value=legacy.read(id)
        return db.withTransaction{
            check(authorized())
            val dao=db.dao()
            require(dao.profiles().any{it.id==id})
            dao.importPracticePreferences(row(id,value))
            checked(checkNotNull(dao.practicePreferences(id))).also{check(authorized())}
        }
    }
    suspend fun save(id:String,value:ProfilePracticePreferences,authorized:()->Boolean={true}){
        db.withTransaction{
            read(id,authorized)
            check(authorized())
            checked(checkNotNull(db.dao().practicePreferences(id)))
            db.dao().savePracticePreferences(row(id,value));check(authorized())
        }
    }
    suspend fun migrateAll(authorized:()->Boolean={true}){for(profile in db.dao().profiles()){check(authorized());read(profile.id,authorized)}}
    companion object{
        fun checked(row:ProfilePracticeRow):ProfilePracticePreferences{
            require(UUID.fromString(row.profileId).toString()==row.profileId)
            return ProfilePracticeSchema.decode(row.version,row.modality,row.sensitivity,row.sound)
        }
        fun row(id:String,value:ProfilePracticePreferences)=ProfilePracticeRow(id,ProfilePracticeSchema.VERSION,value.modality.name,value.sensitivity.name,value.sound).also{checked(it)}
    }
}
