package br.com.mundomagia.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName="profiles")
data class ProfileRow(@PrimaryKey val id:String,val nickname:String,val handedness:String)
@Entity(tableName="practice_attempts",foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class PracticeRow(@PrimaryKey val id:String,val profileId:String,val gestureId:String,val accepted:Boolean,val simulated:Boolean,val createdAt:Long)
@Dao interface LocalDao {
    @Query("SELECT * FROM profiles ORDER BY nickname,id") suspend fun profiles():List<ProfileRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun createProfile(profile:ProfileRow)
    @Update suspend fun updateProfile(profile:ProfileRow):Int
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun recordAttempt(attempt:PracticeRow)
    @Query("SELECT COUNT(*) FROM practice_attempts WHERE profileId=:profileId AND simulated=1") suspend fun attempts(profileId:String):Int
    @Query("SELECT COUNT(*) FROM practice_attempts WHERE profileId=:profileId AND simulated=1 AND accepted=1") suspend fun successes(profileId:String):Int
}
@Database(entities=[ProfileRow::class,PracticeRow::class],version=2,exportSchema=true)
abstract class LocalDatabase:RoomDatabase(){
    abstract fun dao():LocalDao
    companion object {
        val MIGRATION_1_2=object:Migration(1,2){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS practice_attempts (id TEXT NOT NULL PRIMARY KEY, profileId TEXT NOT NULL, gestureId TEXT NOT NULL, accepted INTEGER NOT NULL, simulated INTEGER NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_practice_attempts_profileId ON practice_attempts(profileId)")
            }
        }
        @Volatile private var instance:LocalDatabase?=null
        fun get(context:Context):LocalDatabase=instance?:synchronized(this){
            instance?:Room.databaseBuilder(context.applicationContext,LocalDatabase::class.java,"mundo_magia.db")
                .addMigrations(MIGRATION_1_2).build().also{instance=it}
        }
    }
}
