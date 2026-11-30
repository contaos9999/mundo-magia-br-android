package br.com.mundomagia.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName="profiles")
data class ProfileRow(@PrimaryKey val id:String,val nickname:String,val handedness:String)
@Entity(tableName="practice_attempts",foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class PracticeRow(@PrimaryKey val id:String,val profileId:String,val gestureId:String,val accepted:Boolean,val simulated:Boolean,val createdAt:Long)
@Entity(tableName="favorites",primaryKeys=["profileId","spellId"],foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class FavoriteRow(val profileId:String,val spellId:String)
@Entity(tableName="school_credits",primaryKeys=["profileId","lessonId"],foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class SchoolCreditRow(val profileId:String,val lessonId:String,val rulesVersion:Int,val completedAt:Long)
@Dao interface LocalDao {
    @Query("SELECT * FROM school_credits WHERE profileId=:profileId ORDER BY lessonId") suspend fun schoolCredits(profileId:String):List<SchoolCreditRow>
    @Query("SELECT * FROM school_credits ORDER BY profileId,lessonId") suspend fun allSchoolCredits():List<SchoolCreditRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun recordSchoolCredit(row:SchoolCreditRow)
    @Query("SELECT * FROM practice_attempts ORDER BY id") suspend fun allAttempts():List<PracticeRow>
    @Query("SELECT * FROM favorites ORDER BY profileId,spellId") suspend fun allFavorites():List<FavoriteRow>
    @Query("SELECT spellId FROM favorites WHERE profileId=:profileId ORDER BY spellId") suspend fun favorites(profileId:String):List<String>
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun addFavorite(row:FavoriteRow):Long
    @Query("DELETE FROM favorites WHERE profileId=:profileId AND spellId=:spellId") suspend fun removeFavorite(profileId:String,spellId:String):Int
    @Query("SELECT * FROM profiles ORDER BY nickname,id") suspend fun profiles():List<ProfileRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun createProfile(profile:ProfileRow)
    @Update suspend fun updateProfile(profile:ProfileRow):Int
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun recordAttempt(attempt:PracticeRow)
    @Query("SELECT COUNT(*) FROM practice_attempts WHERE profileId=:profileId AND simulated=1") suspend fun attempts(profileId:String):Int
    @Query("SELECT COUNT(*) FROM practice_attempts WHERE profileId=:profileId AND simulated=1 AND accepted=1") suspend fun successes(profileId:String):Int
}
@Database(entities=[ProfileRow::class,PracticeRow::class,FavoriteRow::class,SchoolCreditRow::class],version=4,exportSchema=true)
abstract class LocalDatabase:RoomDatabase(){
    abstract fun dao():LocalDao
    companion object {
        val MIGRATION_1_2=object:Migration(1,2){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS practice_attempts (id TEXT NOT NULL PRIMARY KEY, profileId TEXT NOT NULL, gestureId TEXT NOT NULL, accepted INTEGER NOT NULL, simulated INTEGER NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_practice_attempts_profileId ON practice_attempts(profileId)")
            }
        }
        val MIGRATION_2_3=object:Migration(2,3){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS favorites (profileId TEXT NOT NULL, spellId TEXT NOT NULL, PRIMARY KEY(profileId,spellId), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_favorites_profileId ON favorites(profileId)")
            }
        }
        val MIGRATION_3_4=object:Migration(3,4){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS school_credits (profileId TEXT NOT NULL, lessonId TEXT NOT NULL, rulesVersion INTEGER NOT NULL, completedAt INTEGER NOT NULL, PRIMARY KEY(profileId,lessonId), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_school_credits_profileId ON school_credits(profileId)")
            }
        }
        @Volatile private var instance:LocalDatabase?=null
        fun get(context:Context):LocalDatabase=instance?:synchronized(this){
            instance?:Room.databaseBuilder(context.applicationContext,LocalDatabase::class.java,"mundo_magia.db")
                .addMigrations(MIGRATION_1_2,MIGRATION_2_3,MIGRATION_3_4).build().also{instance=it}
        }
    }
}
