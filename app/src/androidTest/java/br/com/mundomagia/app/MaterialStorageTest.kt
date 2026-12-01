package br.com.mundomagia.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.BackupCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MaterialStorageTest {
    @Test fun corruptAndFutureBackupPreserveAllExistingData()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString()
        val pass="senha local exclusiva de teste".toCharArray()
        try{
            db.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"))
            db.dao().recordAttempt(PracticeRow(UUID.randomUUID().toString(),p,"lab.line.up",true,true,1))
            db.dao().addFavorite(FavoriteRow(p,"lumos"))
            db.dao().recordSchoolCredit(SchoolCreditRow(p,"year1-light",1,1))
            db.dao().recordDuel(DuelResultRow(UUID.randomUUID().toString(),p,"virtual-bot","FIRST_WINS",1))
            db.dao().saveAdventure(AdventureProgressRow(p,"library",1,"shelf",true))
            db.dao().saveMiniGame(MiniGameProgressRow(p,"MEMORY",1,true))
            val good=LocalBackup.export(db,pass)
            val before=BackupCipher.decrypt(good,pass)
            val damaged=good.copyOf().apply{this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()}
            val future=BackupCipher.encrypt(JSONObject(before.toString(Charsets.UTF_8)).put("schema",999).toString().toByteArray(),pass)
            for(file in listOf(damaged,good.copyOf(20),future)){
                val failure=runCatching{LocalBackup.restore(db,file,pass)}.exceptionOrNull()
                assertNotNull("Importação incompatível aceita",failure)
                val after=BackupCipher.decrypt(LocalBackup.export(db,pass),pass)
                assertArrayEquals("Dados anteriores foram alterados",before,after)
                after.fill(0)
            }
            before.fill(0)
        }finally{pass.fill('\u0000');db.close()}
        Unit
    }
    @Test fun futureAndInvalidRoomFixturesNeverEraseOrForceMigration()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        for(version in listOf(99,6)){
            val name="mmb-adjudication-"+UUID.randomUUID()+".db"
            val path=ctx.getDatabasePath(name)
            val marker="keep-"+UUID.randomUUID()
            try{
                ctx.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use{old->
                    old.execSQL("CREATE TABLE profiles (id TEXT PRIMARY KEY NOT NULL, nickname TEXT NOT NULL, handedness TEXT NOT NULL)")
                    old.execSQL("INSERT INTO profiles VALUES (?, 'Preservar', 'RIGHT')",arrayOf(marker))
                    old.execSQL("CREATE TABLE protected_marker (value TEXT NOT NULL)")
                    old.execSQL("INSERT INTO protected_marker VALUES (?)",arrayOf(marker))
                    old.version=version
                }
                val db=Room.databaseBuilder(ctx,LocalDatabase::class.java,name)
                    .addMigrations(LocalDatabase.MIGRATION_1_2,LocalDatabase.MIGRATION_2_3,LocalDatabase.MIGRATION_3_4,LocalDatabase.MIGRATION_4_5,LocalDatabase.MIGRATION_5_6,LocalDatabase.MIGRATION_6_7,LocalDatabase.MIGRATION_7_8,LocalDatabase.MIGRATION_8_9).build()
                try{
                    assertTrue("Fixture inválida aceita",runCatching{withContext(Dispatchers.IO){db.openHelper.writableDatabase}}.isFailure)
                }finally{db.close()}
                SQLiteDatabase.openDatabase(path.absolutePath,null,SQLiteDatabase.OPEN_READONLY).use{raw->
                    assertEquals(version,raw.version)
                    for(table in listOf("profiles","protected_marker")){
                        raw.rawQuery("SELECT "+(if(table=="profiles")"id" else "value")+" FROM "+table,null).use{cursor->
                            assertTrue(cursor.moveToFirst());assertEquals(marker,cursor.getString(0));assertFalse(cursor.moveToNext())
                        }
                    }
                    raw.rawQuery("SELECT count(*) FROM sqlite_master WHERE type='table' AND name='mini_game_progress'",null).use{c->assertTrue(c.moveToFirst());assertEquals(0,c.getInt(0))}
                }
            }finally{ctx.deleteDatabase(name)}
        }
        Unit
    }
}
