package br.com.mundomagia.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalDatabaseTest {
 @Test fun preservesVersionOneProfileAndIsolatesAttempts()=runBlocking {
    val context=ApplicationProvider.getApplicationContext<Context>()
    val name="migration-test.db"
    context.deleteDatabase(name)
    context.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use{old->
        old.execSQL("CREATE TABLE profiles (id TEXT NOT NULL PRIMARY KEY, nickname TEXT NOT NULL, handedness TEXT NOT NULL)")
        old.execSQL("INSERT INTO profiles VALUES ('p1','Perfil 1','RIGHT')")
        old.version=1
    }
    val db=Room.databaseBuilder(context,LocalDatabase::class.java,name).addMigrations(LocalDatabase.MIGRATION_1_2,LocalDatabase.MIGRATION_2_3,LocalDatabase.MIGRATION_3_4,LocalDatabase.MIGRATION_4_5,LocalDatabase.MIGRATION_5_6,LocalDatabase.MIGRATION_6_7,LocalDatabase.MIGRATION_7_8).build()
    try{
        val dao=db.dao()
        assertEquals("Perfil 1",dao.profiles().single().nickname)
        dao.createProfile(ProfileRow("p2","Perfil 2","LEFT"))
        dao.recordAttempt(PracticeRow("a1","p1","lab.line.up",true,true,1))
        dao.recordAttempt(PracticeRow("a2","p2","lab.line.left",false,true,2))
        assertEquals(1,dao.attempts("p1"));assertEquals(1,dao.successes("p1"))
        assertEquals(1,dao.attempts("p2"));assertEquals(0,dao.successes("p2"))
        dao.addFavorite(FavoriteRow("p1","lumos"));dao.addFavorite(FavoriteRow("p1","lumos"));dao.addFavorite(FavoriteRow("p2","nox"))
        assertEquals(listOf("lumos"),dao.favorites("p1"));assertEquals(listOf("nox"),dao.favorites("p2"))
        dao.removeFavorite("p1","lumos");assertTrue(dao.favorites("p1").isEmpty());assertEquals(listOf("nox"),dao.favorites("p2"))
        dao.recordSchoolCredit(SchoolCreditRow("p1","year1-light",1,1));assertEquals(1,dao.schoolCredits("p1").size);assertTrue(dao.schoolCredits("p2").isEmpty())
        dao.recordDuel(DuelResultRow("m1","p1","p2","FIRST_WINS",1));assertEquals(1,dao.allDuels().size)
        dao.saveAdventure(AdventureProgressRow("p1","library",1,"shelf",true));assertNull(dao.adventure("p2","library"));assertEquals("shelf",dao.adventure("p1","library")?.node)
        dao.saveMiniGame(MiniGameProgressRow("p1","MEMORY",2,true));assertTrue(dao.miniGames("p2").isEmpty());assertEquals(2,dao.miniGames("p1").single().rounds)
    }finally{db.close();context.deleteDatabase(name)}
    Unit
 }
}
