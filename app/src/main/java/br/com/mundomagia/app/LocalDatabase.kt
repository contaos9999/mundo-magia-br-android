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
/** What only happened once and no other row proves: an ending that was reached, a mission that was finished. [day] is the local day. */
@Entity(tableName="house_deeds",primaryKeys=["profileId","deed"],foreignKeys=[ForeignKey(entity=ProfileRow::class,parentColumns=["id"],childColumns=["profileId"],onDelete=ForeignKey.CASCADE)],indices=[Index("profileId")])
data class HouseDeedRow(val profileId:String,val deed:String,val day:Long)
/** One wizard and everything that gives points to the house. */
data class HouseMember(val id:String,val nickname:String,val house:String,@Embedded val companion:br.com.mundomagia.domain.CompanionFacts,@Embedded val facts:br.com.mundomagia.domain.HouseFacts)
data class TodayCounts(val practices:Int,val duels:Int,val lessons:Int,val credits:Int)

private const val COMPANION_COUNTS="""
        (SELECT COUNT(*) FROM practice_attempts WHERE profileId=p.id AND accepted=1) AS acceptedPractices,
        (SELECT COUNT(*) FROM school_credits WHERE profileId=p.id AND rulesVersion=1) AS completedLessons,
        (SELECT COUNT(*) FROM adventure_progress WHERE profileId=p.id AND version=1 AND node IN ('end','end_alt')) AS completedAdventures,
        (SELECT COUNT(*) FROM mini_game_progress WHERE profileId=p.id AND rounds=3) AS completedGames,
        (SELECT COUNT(*) FROM duel_results WHERE confirmedLocally=1 AND (firstId=p.id OR secondId=p.id)) AS completedDuels,
        (SELECT COUNT(*) FROM duel_results WHERE confirmedLocally=1 AND ((firstId=p.id AND outcome='FIRST_WINS') OR (secondId=p.id AND outcome='SECOND_WINS'))) AS wins,
        (SELECT COUNT(*) FROM duel_results WHERE confirmedLocally=0 AND (firstId=p.id OR secondId=p.id)) AS archivedDuels,
        (SELECT COUNT(*) FROM duel_results WHERE confirmedLocally=0 AND ((firstId=p.id AND outcome='FIRST_WINS') OR (secondId=p.id AND outcome='SECOND_WINS'))) AS archivedWins"""
private const val DAY_MS=86_400_000L
/** Repeating is welcome and has a daily limit, so nobody needs to play for hours. An ending saved before this table existed counts too. */
private const val HOUSE_COUNTS="""
        (SELECT COALESCE(SUM(MIN(n,${br.com.mundomagia.domain.HousePoints.PRACTICES_A_DAY})),0) FROM (SELECT COUNT(*) AS n FROM practice_attempts WHERE profileId=p.id AND accepted=1 GROUP BY createdAt/$DAY_MS)) AS practices,
        (SELECT COALESCE(SUM(MIN(n,${br.com.mundomagia.domain.HousePoints.DUELS_A_DAY})),0) FROM (SELECT COUNT(*) AS n FROM duel_results WHERE firstId=p.id OR secondId=p.id GROUP BY completedAt/$DAY_MS)) AS duels,
        (SELECT COALESCE(SUM(MIN(n,${br.com.mundomagia.domain.HousePoints.DUELS_A_DAY})),0) FROM (SELECT COUNT(*) AS n FROM duel_results WHERE (firstId=p.id AND outcome='FIRST_WINS') OR (secondId=p.id AND outcome='SECOND_WINS') GROUP BY completedAt/$DAY_MS)) AS wonDuels,
        (SELECT COUNT(*) FROM (SELECT deed FROM house_deeds WHERE profileId=p.id AND deed LIKE 'story:%' UNION SELECT 'story:'||story||':'||node FROM adventure_progress WHERE profileId=p.id AND version=1 AND node IN ('end','end_alt'))) AS endings,
        (SELECT COUNT(*) FROM house_deeds WHERE profileId=p.id AND deed LIKE 'mission:%') AS missions"""
@Dao interface LocalDao {
    @Query("SELECT p.id,p.nickname,p.house,$COMPANION_COUNTS,$HOUSE_COUNTS FROM profiles p WHERE p.house=:house ORDER BY p.nickname,p.id") fun houseMembers(house:String):kotlinx.coroutines.flow.Flow<List<HouseMember>>
    @Query("""SELECT
        (SELECT COUNT(*) FROM practice_attempts WHERE profileId=:profileId AND accepted=1 AND createdAt>=:from AND createdAt<:until) AS practices,
        (SELECT COUNT(*) FROM duel_results WHERE (firstId=:profileId OR secondId=:profileId) AND completedAt>=:from AND completedAt<:until) AS duels,
        (SELECT COUNT(*) FROM school_credits WHERE profileId=:profileId AND completedAt>=:from AND completedAt<:until) AS lessons,
        (SELECT COUNT(*) FROM school_credits WHERE profileId=:profileId) AS credits""")
    suspend fun todayCounts(profileId:String,from:Long,until:Long):TodayCounts
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun addDeed(row:HouseDeedRow):Long
    @Query("SELECT * FROM house_deeds WHERE profileId=:profileId ORDER BY deed") suspend fun deeds(profileId:String):List<HouseDeedRow>
    @Query("SELECT * FROM house_deeds WHERE profileId=:profileId ORDER BY deed") fun observeDeeds(profileId:String):kotlinx.coroutines.flow.Flow<List<HouseDeedRow>>
    @Query("SELECT * FROM house_deeds ORDER BY profileId,deed") suspend fun allDeeds():List<HouseDeedRow>
    @Query("SELECT * FROM house_deeds ORDER BY deed LIKE 'mission:%',day DESC,profileId,deed LIMIT :limit") suspend fun deedsForBackup(limit:Int):List<HouseDeedRow>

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

    @Query("SELECT $COMPANION_COUNTS FROM profiles p WHERE p.id=:profileId")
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
@Database(entities=[ProfileRow::class,PracticeRow::class,FavoriteRow::class,SchoolCreditRow::class,DuelResultRow::class,AdventureProgressRow::class,MiniGameProgressRow::class,PersonalSpellRow::class,ProfilePracticeRow::class,HouseDeedRow::class],version=13,exportSchema=true)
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
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN house TEXT NOT NULL DEFAULT ''")
            }
        }
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS house_deeds (profileId TEXT NOT NULL, deed TEXT NOT NULL, day INTEGER NOT NULL, PRIMARY KEY(profileId,deed), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_house_deeds_profileId ON house_deeds(profileId)")
            }
        }
        /** The complete non-destructive migration chain; production and tests use the same registry. */
        internal fun migrations():Array<Migration> = arrayOf(MIGRATION_1_2,MIGRATION_2_3,MIGRATION_3_4,MIGRATION_4_5,MIGRATION_5_6,MIGRATION_6_7,MIGRATION_7_8,MIGRATION_8_9,MIGRATION_9_10,MIGRATION_10_11,MIGRATION_11_12,MIGRATION_12_13)
        @Volatile private var instance:LocalDatabase?=null
        fun get(context:Context):LocalDatabase=instance?:synchronized(this){
            instance?:Room.databaseBuilder(context.applicationContext,LocalDatabase::class.java,"mundo_magia.db")
                .addMigrations(*migrations()).build().also{instance=it}
        }
    }
}
