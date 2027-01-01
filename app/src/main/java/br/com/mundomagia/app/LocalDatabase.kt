package br.com.mundomagia.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName="profiles")
data class ProfileRow(@PrimaryKey val id:String,val nickname:String,val handedness:String,@ColumnInfo(defaultValue="''") val house:String="")
@Entity(tableName="practice_attempts",foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class PracticeRow(@PrimaryKey val id:String,val profileId:String,val gestureId:String,val accepted:Boolean,val simulated:Boolean,val createdAt:Long)
@Entity(tableName="favorites",primaryKeys=["profileId","spellId"],foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class FavoriteRow(val profileId:String,val spellId:String)
@Entity(tableName="school_credits",primaryKeys=["profileId","lessonId"],foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class SchoolCreditRow(val profileId:String,val lessonId:String,val rulesVersion:Int,val completedAt:Long)
@Entity(tableName="duel_results")
data class DuelResultRow(
    @PrimaryKey val matchId: String,
    val firstId: String,
    val secondId: String,
    val outcome: String,
    val completedAt: Long,
    @ColumnInfo(defaultValue = "0") val confirmedLocally: Boolean = false,
)
@Entity(tableName="adventure_progress",primaryKeys=["profileId","story"],foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class AdventureProgressRow(val profileId:String,val story:String,val version:Int,val node:String,val paused:Boolean)
@Entity(tableName="mini_game_progress",primaryKeys=["profileId","kind"],foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class MiniGameProgressRow(val profileId:String,val kind:String,val rounds:Int,val paused:Boolean)
@Entity(tableName="personal_spells",foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId"),Index(value=["profileId","normalizedName"],unique=true),Index(value=["profileId","firstGesture","secondGesture"],unique=true)])
data class PersonalSpellRow(@PrimaryKey val id:String,val profileId:String,val name:String,val normalizedName:String,val firstGesture:String,val secondGesture:String,val effect:String)
@Entity(tableName="profile_practice_preferences",foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)])
data class ProfilePracticeRow(@PrimaryKey val profileId:String,val version:Int,val modality:String,val sensitivity:String,@ColumnInfo(defaultValue="1") val sound:Boolean=true)
/** Every saved success of one movement, however old. */
data class MovementTotal(val gestureId:String,val total:Int)
@Dao interface LocalDao {
    @Query("SELECT * FROM profile_practice_preferences WHERE profileId=:id") suspend fun practicePreferences(id:String):ProfilePracticeRow?
    @Query("SELECT * FROM profile_practice_preferences ORDER BY profileId") suspend fun allPracticePreferences():List<ProfilePracticeRow>
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun importPracticePreferences(row:ProfilePracticeRow):Long
    @Upsert suspend fun savePracticePreferences(row:ProfilePracticeRow)

    @Query("SELECT * FROM personal_spells WHERE profileId=:profileId ORDER BY normalizedName,id") suspend fun personalSpells(profileId:String):List<PersonalSpellRow>
    @Query("SELECT * FROM personal_spells WHERE profileId=:profileId ORDER BY normalizedName,id") fun observePersonalSpells(profileId:String):kotlinx.coroutines.flow.Flow<List<PersonalSpellRow>>
    @Query("SELECT * FROM personal_spells ORDER BY profileId,normalizedName,id") suspend fun allPersonalSpells():List<PersonalSpellRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun insertPersonalSpell(row:PersonalSpellRow)
    @Update suspend fun updatePersonalSpell(row: PersonalSpellRow): Int
    @Delete suspend fun deletePersonalSpell(row: PersonalSpellRow): Int

    @Query("""SELECT
        (SELECT COUNT(*) FROM practice_attempts WHERE profileId=:profileId AND accepted=1) AS acceptedPractices,
        (SELECT COUNT(*) FROM school_credits WHERE profileId=:profileId AND rulesVersion=1) AS completedLessons,
        (SELECT COUNT(*) FROM adventure_progress WHERE profileId=:profileId AND version=1 AND node IN ('end','end_alt')) AS completedAdventures,
        (SELECT COUNT(*) FROM mini_game_progress WHERE profileId=:profileId AND rounds=3) AS completedGames,
        (SELECT COUNT(*) FROM duel_results WHERE confirmedLocally=1 AND (firstId=:profileId OR secondId=:profileId)) AS completedDuels,
        (SELECT COUNT(*) FROM duel_results WHERE confirmedLocally=1 AND ((firstId=:profileId AND outcome='FIRST_WINS') OR (secondId=:profileId AND outcome='SECOND_WINS'))) AS wins,
        (SELECT COUNT(*) FROM duel_results WHERE confirmedLocally=0 AND (firstId=:profileId OR secondId=:profileId)) AS archivedDuels,
        (SELECT COUNT(*) FROM duel_results WHERE confirmedLocally=0 AND ((firstId=:profileId AND outcome='FIRST_WINS') OR (secondId=:profileId AND outcome='SECOND_WINS'))) AS archivedWins
        FROM profiles WHERE id=:profileId""")
    fun companionFacts(profileId:String):kotlinx.coroutines.flow.Flow<br.com.mundomagia.domain.CompanionFacts?>

    @Query("SELECT * FROM mini_game_progress WHERE profileId=:profileId ORDER BY kind") suspend fun miniGames(profileId:String):List<MiniGameProgressRow>
    @Query("SELECT * FROM mini_game_progress ORDER BY profileId,kind") suspend fun allMiniGames():List<MiniGameProgressRow>
    @Upsert suspend fun saveMiniGame(row:MiniGameProgressRow)
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun importMiniGame(row:MiniGameProgressRow)
    @Query("SELECT * FROM adventure_progress WHERE profileId=:profileId AND story=:story") suspend fun adventure(profileId:String,story:String):AdventureProgressRow?
    @Query("SELECT * FROM adventure_progress ORDER BY profileId,story") suspend fun allAdventures():List<AdventureProgressRow>
    @Upsert suspend fun saveAdventure(row:AdventureProgressRow)
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun importLegacyAdventure(row:AdventureProgressRow):Long
    @Query("SELECT * FROM duel_results ORDER BY matchId") suspend fun allDuels():List<DuelResultRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun recordDuel(row:DuelResultRow)
    @Query("SELECT * FROM practice_attempts WHERE profileId=:profileId ORDER BY createdAt DESC,id LIMIT 1000") suspend fun recentPractice(profileId:String):List<PracticeRow>
    @Query("SELECT * FROM school_credits WHERE profileId=:profileId ORDER BY lessonId") suspend fun schoolCredits(profileId:String):List<SchoolCreditRow>
    @Query("SELECT * FROM school_credits ORDER BY profileId,lessonId") suspend fun allSchoolCredits():List<SchoolCreditRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun recordSchoolCredit(row:SchoolCreditRow)
    @Query("SELECT * FROM practice_attempts ORDER BY id") suspend fun allAttempts():List<PracticeRow>
    @Query("SELECT * FROM practice_attempts ORDER BY accepted DESC,createdAt DESC,id LIMIT :limit") suspend fun attemptsForBackup(limit:Int):List<PracticeRow>
    @Query("SELECT * FROM duel_results ORDER BY completedAt DESC,matchId LIMIT :limit") suspend fun duelsForBackup(limit:Int):List<DuelResultRow>
    @Query("SELECT gestureId,COUNT(*) AS total FROM practice_attempts WHERE profileId=:profileId AND accepted=1 GROUP BY gestureId") suspend fun successesByMovement(profileId:String):List<MovementTotal>
    @Query("SELECT * FROM favorites ORDER BY profileId,spellId") suspend fun allFavorites():List<FavoriteRow>
    @Query("SELECT spellId FROM favorites WHERE profileId=:profileId ORDER BY spellId") suspend fun favorites(profileId:String):List<String>
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun addFavorite(row:FavoriteRow):Long
    @Query("DELETE FROM favorites WHERE profileId=:profileId AND spellId=:spellId") suspend fun removeFavorite(profileId:String,spellId:String):Int
    @Query("SELECT * FROM profiles WHERE id=:id") fun observeProfile(id:String):kotlinx.coroutines.flow.Flow<ProfileRow?>
    @Query("SELECT * FROM profiles ORDER BY nickname,id") suspend fun profiles():List<ProfileRow>
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun createProfile(profile:ProfileRow)
    @Update suspend fun updateProfile(profile:ProfileRow):Int
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun recordAttempt(attempt:PracticeRow)
    @Query("SELECT COUNT(*) FROM practice_attempts WHERE profileId=:profileId") suspend fun attempts(profileId:String):Int
    @Query("SELECT COUNT(*) FROM practice_attempts WHERE profileId=:profileId AND accepted=1") suspend fun successes(profileId:String):Int
}
@Database(entities=[ProfileRow::class,PracticeRow::class,FavoriteRow::class,SchoolCreditRow::class,DuelResultRow::class,AdventureProgressRow::class,MiniGameProgressRow::class,PersonalSpellRow::class,ProfilePracticeRow::class],version=12,exportSchema=true)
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
        val MIGRATION_4_5=object:Migration(4,5){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS duel_results (matchId TEXT NOT NULL PRIMARY KEY, firstId TEXT NOT NULL, secondId TEXT NOT NULL, outcome TEXT NOT NULL, completedAt INTEGER NOT NULL)")
            }
        }
        val MIGRATION_5_6=object:Migration(5,6){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS adventure_progress (profileId TEXT NOT NULL, story TEXT NOT NULL, version INTEGER NOT NULL, node TEXT NOT NULL, paused INTEGER NOT NULL, PRIMARY KEY(profileId,story), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_adventure_progress_profileId ON adventure_progress(profileId)")
            }
        }
        val MIGRATION_6_7=object:Migration(6,7){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS mini_game_progress (profileId TEXT NOT NULL, kind TEXT NOT NULL, rounds INTEGER NOT NULL, paused INTEGER NOT NULL, PRIMARY KEY(profileId,kind), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mini_game_progress_profileId ON mini_game_progress(profileId)")
            }
        }
        val MIGRATION_7_8=object:Migration(7,8){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS personal_spells (id TEXT NOT NULL PRIMARY KEY, profileId TEXT NOT NULL, name TEXT NOT NULL, normalizedName TEXT NOT NULL, firstGesture TEXT NOT NULL, secondGesture TEXT NOT NULL, effect TEXT NOT NULL, FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_personal_spells_profileId ON personal_spells(profileId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_personal_spells_profileId_normalizedName ON personal_spells(profileId,normalizedName)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_personal_spells_profileId_firstGesture_secondGesture ON personal_spells(profileId,firstGesture,secondGesture)")
            }
        }
        val MIGRATION_8_9=object:Migration(8,9){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("CREATE TABLE IF NOT EXISTS profile_practice_preferences (profileId TEXT NOT NULL PRIMARY KEY, version INTEGER NOT NULL, modality TEXT NOT NULL, sensitivity TEXT NOT NULL, FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            }
        }
        val MIGRATION_9_10=object:Migration(9,10){
            override fun migrate(db:SupportSQLiteDatabase){
                db.execSQL("ALTER TABLE profile_practice_preferences ADD COLUMN sound INTEGER NOT NULL DEFAULT 1")
            }
        }
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE duel_results ADD COLUMN confirmedLocally INTEGER NOT NULL DEFAULT 0")
            }
        }
        /** The complete non-destructive migration chain; production and tests use the same registry. */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN house TEXT NOT NULL DEFAULT ''")
            }
        }
        internal fun migrations():Array<Migration> = arrayOf(MIGRATION_1_2,MIGRATION_2_3,MIGRATION_3_4,MIGRATION_4_5,MIGRATION_5_6,MIGRATION_6_7,MIGRATION_7_8,MIGRATION_8_9,MIGRATION_9_10,MIGRATION_10_11,MIGRATION_11_12)
        @Volatile private var instance:LocalDatabase?=null
        fun get(context:Context):LocalDatabase=instance?:synchronized(this){
            instance?:Room.databaseBuilder(context.applicationContext,LocalDatabase::class.java,"mundo_magia.db")
                .addMigrations(*migrations()).build().also{instance=it}
        }
    }
}
