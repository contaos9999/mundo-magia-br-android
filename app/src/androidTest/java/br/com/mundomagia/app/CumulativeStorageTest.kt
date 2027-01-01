package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Independently frozen schema fixtures. Not a substitute for installing historical APK releases. */
@RunWith(AndroidJUnit4::class)
class CumulativeStorageTest {
    private val historicalTables=listOf(
            listOf("CREATE TABLE practice_attempts (id TEXT NOT NULL PRIMARY KEY, profileId TEXT NOT NULL, gestureId TEXT NOT NULL, accepted INTEGER NOT NULL, simulated INTEGER NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                "CREATE INDEX index_practice_attempts_profileId ON practice_attempts(profileId)"),
            listOf("CREATE TABLE favorites (profileId TEXT NOT NULL, spellId TEXT NOT NULL, PRIMARY KEY(profileId,spellId), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                "CREATE INDEX index_favorites_profileId ON favorites(profileId)"),
            listOf("CREATE TABLE school_credits (profileId TEXT NOT NULL, lessonId TEXT NOT NULL, rulesVersion INTEGER NOT NULL, completedAt INTEGER NOT NULL, PRIMARY KEY(profileId,lessonId), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                "CREATE INDEX index_school_credits_profileId ON school_credits(profileId)"),
            listOf("CREATE TABLE duel_results (matchId TEXT NOT NULL PRIMARY KEY, firstId TEXT NOT NULL, secondId TEXT NOT NULL, outcome TEXT NOT NULL, completedAt INTEGER NOT NULL)"),
            listOf("CREATE TABLE adventure_progress (profileId TEXT NOT NULL, story TEXT NOT NULL, version INTEGER NOT NULL, node TEXT NOT NULL, paused INTEGER NOT NULL, PRIMARY KEY(profileId,story), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                "CREATE INDEX index_adventure_progress_profileId ON adventure_progress(profileId)"),
            listOf("CREATE TABLE mini_game_progress (profileId TEXT NOT NULL, kind TEXT NOT NULL, rounds INTEGER NOT NULL, paused INTEGER NOT NULL, PRIMARY KEY(profileId,kind), FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                "CREATE INDEX index_mini_game_progress_profileId ON mini_game_progress(profileId)"),
            listOf("CREATE TABLE personal_spells (id TEXT NOT NULL PRIMARY KEY, profileId TEXT NOT NULL, name TEXT NOT NULL, normalizedName TEXT NOT NULL, firstGesture TEXT NOT NULL, secondGesture TEXT NOT NULL, effect TEXT NOT NULL, FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                "CREATE INDEX index_personal_spells_profileId ON personal_spells(profileId)",
                "CREATE UNIQUE INDEX index_personal_spells_profileId_normalizedName ON personal_spells(profileId,normalizedName)",
                "CREATE UNIQUE INDEX index_personal_spells_profileId_firstGesture_secondGesture ON personal_spells(profileId,firstGesture,secondGesture)"),
            listOf("CREATE TABLE profile_practice_preferences (profileId TEXT NOT NULL PRIMARY KEY, version INTEGER NOT NULL, modality TEXT NOT NULL, sensitivity TEXT NOT NULL, FOREIGN KEY(profileId) REFERENCES profiles(id) ON UPDATE NO ACTION ON DELETE CASCADE)"),
            listOf("ALTER TABLE profile_practice_preferences ADD COLUMN sound INTEGER NOT NULL DEFAULT 1")
    )
    @Test fun backupAndUpgradePreserveTwoProfilesAndExcludeActualStoredCredentials()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        val name="e2e-upgrade-"+UUID.randomUUID()+".db"
        val prefsFile=java.io.File(ctx.cacheDir,"e2e-upgrade-"+UUID.randomUUID()+".preferences_pb")
        val job=kotlinx.coroutines.SupervisorJob()
        val legacy=ProfilePracticeStore(androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
            scope=kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO+job),produceFile={prefsFile}))
        val first=ProfilePracticePreferences(PracticeModality.VOICE,Sensitivity.STRICT)
        val second=ProfilePracticePreferences(PracticeModality.TOUCH,Sensitivity.VERY_STRICT)
        val authority=ProtectedSessionAuthority{1000L}
        val pass="senha de backup fixture longa".toCharArray()
        val ns="e2e-backup-"+UUID.randomUUID()
        val pin="815703"
        val secret=("synthetic-credential-"+UUID.randomUUID()).toCharArray()
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,"192.168.100.27",UUID.randomUUID().toString().replace("-","").repeat(2)))
        val tv=TvCredentialVault(ctx)
        val destination=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        try{
            // A password kept by an older version never travels in the copy.
            assertTrue(ctx.getSharedPreferences(ns,Context.MODE_PRIVATE).edit().putString("verifier",pin).commit())
            assertTrue(tv.save(target,secret,true,tv.generation(target)))
            val stored=checkNotNull(tv.read(target,true))
            try{assertArrayEquals(secret,stored)}finally{stored.fill('\u0000')}
            legacy.save(p,first);legacy.save(q,second)
            ctx.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use{old->
                old.execSQL("CREATE TABLE profiles (id TEXT NOT NULL PRIMARY KEY, nickname TEXT NOT NULL, handedness TEXT NOT NULL)")
                old.execSQL("INSERT INTO profiles VALUES (?, 'Primeiro', 'LEFT')",arrayOf(p))
                old.execSQL("INSERT INTO profiles VALUES (?, 'Segundo', 'RIGHT')",arrayOf(q))
                historicalTables.take(3).flatten().forEach{old.execSQL(it)}
                old.execSQL("INSERT INTO practice_attempts VALUES (?, ?, 'lab.line.up', 1, 1, 10)",arrayOf(UUID.randomUUID().toString(),p))
                old.execSQL("INSERT INTO favorites VALUES (?, 'lumos')",arrayOf(p))
                old.execSQL("INSERT INTO favorites VALUES (?, 'nox')",arrayOf(q))
                old.execSQL("INSERT INTO school_credits VALUES (?, 'year1-light', 1, 10)",arrayOf(p))
                old.version=4
            }
            val upgraded=Room.databaseBuilder(ctx,LocalDatabase::class.java,name).addMigrations(*LocalDatabase.migrations()).build()
            try{
                val original=authority.securityContext()
                authority.revokeAll()
                assertFalse(LocalUpgrade.migrateAuthorized(ctx,upgraded,legacy,authority,original))
                assertTrue(LocalUpgrade.migrateAuthorized(ctx,upgraded,legacy,authority,authority.securityContext()))
                val dao=upgraded.dao()
                assertEquals(2,dao.profiles().size)
                assertEquals(1,dao.successes(p));assertEquals(0,dao.successes(q))
                assertEquals(listOf("lumos"),dao.favorites(p));assertEquals(listOf("nox"),dao.favorites(q))
                assertEquals(first,ProfilePracticeRepository.checked(checkNotNull(dao.practicePreferences(p))))
                assertEquals(second,ProfilePracticeRepository.checked(checkNotNull(dao.practicePreferences(q))))
                val security=authority.securityContext()
                val archive=checkNotNull(LocalBackup.exportAuthorized(upgraded,pass,authority,security))
                try{
                    val plain=BackupCipher.decrypt(archive,pass)
                    try{
                        val raw=plain.toString(Charsets.UTF_8)
                        val json=JSONObject(raw)
                        assertEquals(setOf("schema","profiles","attempts","favorites","school","duels","adventures","games","spells","practicePreferences","deeds"),json.keys().asSequence().toSet())
                        assertFalse(raw.contains(String(secret)))
                        assertFalse(raw.contains("\""+pin+"\""))
                        assertFalse(raw.contains(target.fingerprint))
                    }finally{plain.fill(0)}
                    authority.revokeAll()
                    assertNull(LocalBackup.restoreAuthorized(destination,archive,pass,authority,security))
                    assertTrue(destination.dao().profiles().isEmpty())
                    assertEquals(2,LocalBackup.restoreAuthorized(destination,archive,pass,authority,authority.securityContext()))
                    val restored=destination.dao()
                    assertEquals(dao.profiles().sortedBy{it.id},restored.profiles().sortedBy{it.id})
                    assertEquals(dao.allAttempts(),restored.allAttempts())
                    assertEquals(dao.allFavorites().sortedBy{it.profileId},restored.allFavorites().sortedBy{it.profileId})
                    assertEquals(dao.allSchoolCredits(),restored.allSchoolCredits())
                    assertEquals(first,ProfilePracticeRepository.checked(checkNotNull(restored.practicePreferences(p))))
                    assertEquals(second,ProfilePracticeRepository.checked(checkNotNull(restored.practicePreferences(q))))
                    assertTrue(runCatching{LocalBackup.restoreAuthorized(destination,archive,pass,authority,authority.securityContext())}.isFailure)
                    assertEquals(2,restored.profiles().size)
                }finally{archive.fill(0)}
            }finally{upgraded.close()}
        }finally{
            authority.revokeAll();secret.fill('\u0000');pass.fill('\u0000')
            destination.close();ctx.deleteDatabase(name)
            job.cancel();job.join();prefsFile.delete()
            tv.revoke(target,true);ctx.deleteSharedPreferences(ns)
        }
        Unit
    }

    @Test fun everyHistoricalRoomSchemaMigratesToNineWithoutLosingRows()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val p=UUID.randomUUID().toString()
        val a=UUID.randomUUID().toString();val m=UUID.randomUUID().toString()
        // Preserve the historical method ID used by the cumulative evidence matrix.
        for(version in 1..10){
            val name="history-"+UUID.randomUUID()+".db"
            try{
                ctx.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use{old->
                    old.execSQL("CREATE TABLE profiles (id TEXT NOT NULL PRIMARY KEY, nickname TEXT NOT NULL, handedness TEXT NOT NULL)")
                    old.execSQL("INSERT INTO profiles VALUES (?, 'Histórico', 'LEFT')",arrayOf(p))
                    historicalTables.take(version-1).flatten().forEach{old.execSQL(it)}
                    if(version>=2)old.execSQL("INSERT INTO practice_attempts VALUES (?, ?, 'lab.line.up', 1, 1, 10)",arrayOf(a,p))
                    if(version>=3)old.execSQL("INSERT INTO favorites VALUES (?, 'lumos')",arrayOf(p))
                    if(version>=4)old.execSQL("INSERT INTO school_credits VALUES (?, 'year1-light', 1, 10)",arrayOf(p))
                    if(version>=5)old.execSQL("INSERT INTO duel_results VALUES (?, ?, 'virtual-bot', 'FIRST_WINS', 10)",arrayOf(m,p))
                    if(version>=6)old.execSQL("INSERT INTO adventure_progress VALUES (?, 'library', 1, 'end', 0)",arrayOf(p))
                    if(version>=7)old.execSQL("INSERT INTO mini_game_progress VALUES (?, 'MEMORY', 3, 0)",arrayOf(p))
                    if(version>=8)old.execSQL("INSERT INTO personal_spells VALUES (?, ?, 'Brilho Antigo', 'brilho antigo', 'DOWN', 'LEFT', 'STAR')",arrayOf("00000000-0000-4000-8000-000000000096",p))
                    if(version>=9)old.execSQL("INSERT INTO profile_practice_preferences (profileId,version,modality,sensitivity) VALUES (?, 1, 'VOICE', 'STRICT')",arrayOf(p))
                    old.version=version
                }
                val db=Room.databaseBuilder(ctx,LocalDatabase::class.java,name)
                    .addMigrations(*LocalDatabase.migrations()).build()
                try{
                    val dao=db.dao()
                    assertEquals(ProfileRow(p,"Histórico","LEFT"),dao.profiles().single())
                    assertEquals(if(version>=2)1 else 0,dao.successes(p))
                    assertEquals(if(version>=3)listOf("lumos") else emptyList<String>(),dao.favorites(p))
                    assertEquals(if(version>=4)1 else 0,dao.schoolCredits(p).size)
                    assertEquals(if(version>=5)1 else 0,dao.allDuels().size)
                    assertTrue(dao.allDuels().none { it.confirmedLocally })
                    assertEquals(if(version>=6)"end" else null,dao.adventure(p,"library")?.node)
                    assertEquals(if(version>=7)1 else 0,dao.miniGames(p).size)
                    assertEquals(if(version>=8)1 else 0,dao.personalSpells(p).size)
                    if(version>=8)assertEquals("Brilho Antigo",PersonalSpellStore.checked(dao.personalSpells(p).single()).name)
                    if(version>=9){
                        val legacy=checkNotNull(dao.practicePreferences(p))
                        assertEquals(ProfilePracticePreferences(PracticeModality.VOICE,Sensitivity.STRICT),ProfilePracticeRepository.checked(legacy))
                        assertTrue(legacy.sound)
                    }else assertNull(dao.practicePreferences(p))
                    val facts=checkNotNull(dao.companionFacts(p).first())
                    assertEquals(if(version>=2)1 else 0,facts.acceptedPractices)
                    assertEquals(if(version>=6)1 else 0,facts.completedAdventures)
                    assertEquals(if(version>=7)1 else 0,facts.completedGames)
                    assertEquals(0, facts.completedDuels)
                    assertEquals(if(version>=6)1 else 0,dao.houseMembers("").first().single().facts.endings)
                    assertEquals(if(version>=5)1 else 0, facts.archivedWins)
                    if (version == 4) {
                        val expected = CompanionRewards.evaluate(facts)
                        assertTrue(expected.medals.any { it.id == "school.first" })
                        val clean = Room.inMemoryDatabaseBuilder(ctx, LocalDatabase::class.java).build()
                        val password = "senha local fixture migração".toCharArray()
                        try {
                            val archive = LocalBackup.export(db, password)
                            assertEquals(1, LocalBackup.restore(clean, archive, password))
                            assertTrue(runCatching { LocalBackup.restore(clean, archive, password) }.isFailure)
                            val actual = checkNotNull(clean.dao().companionFacts(p).first())
                            assertEquals(facts, actual)
                            assertEquals(expected, CompanionRewards.evaluate(actual))
                            assertEquals(1, clean.dao().schoolCredits(p).size)
                        } finally {
                            password.fill('\u0000')
                            clean.close()
                        }
                    }
                    val spell=PersonalSpell(UUID.randomUUID().toString(),p,"Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
                    assertTrue(PersonalSpellStore.save(db,spell,true))
                    assertEquals(spell,PersonalSpellStore.checked(dao.personalSpells(p).single{it.id==spell.id}))
                }finally{db.close()}
            }finally{ctx.deleteDatabase(name)}
        }
        Unit
    }
    @Test fun everyLegacyEncryptedBackupSchemaRestoresAndRoundTrips(){
        runBlocking{
            val ctx=ApplicationProvider.getApplicationContext<Context>()
            val p=UUID.randomUUID().toString()
            val pass="senha fixture histórica longa".toCharArray()
            val src=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
            try{
                val dao=src.dao()
                dao.createProfile(ProfileRow(p,"Histórico","LEFT"))
                dao.recordAttempt(PracticeRow(UUID.randomUUID().toString(),p,LabGesture.UP.id,true,true,10))
                dao.addFavorite(FavoriteRow(p,"lumos"))
                dao.recordSchoolCredit(SchoolCreditRow(p,"year1-light",1,10))
                dao.recordDuel(DuelResultRow(UUID.randomUUID().toString(),p,"virtual-bot","FIRST_WINS",10))
                dao.saveAdventure(AdventureProgressRow(p,"library",1,"end",false))
                dao.saveMiniGame(MiniGameProgressRow(p,"MEMORY",3,false))
                dao.addDeed(HouseDeedRow(p,"story:library:end_alt",20454))
                assertTrue(PersonalSpellStore.save(src,PersonalSpell(UUID.randomUUID().toString(),p,"Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR),true))
                dao.savePracticePreferences(ProfilePracticeRepository.row(p,ProfilePracticePreferences(PracticeModality.VOICE,Sensitivity.STRICT,sound=false)))
                val plain=BackupCipher.decrypt(LocalBackup.export(src,pass),pass)
                try{
                    for(version in 1..11){
                        val fixture=JSONObject(plain.toString(Charsets.UTF_8)).put("schema",version)
                        if(version < 10){
                            val profiles=fixture.getJSONArray("profiles")
                            for(i in 0 until profiles.length()){
                                profiles.getJSONObject(i).remove("house")
                            }
                        }

                        if(version<11)fixture.remove("deeds")
                        val fields=listOf("school","duels","adventures","games","spells","practicePreferences")
                        fields.forEachIndexed{i,key->if(version<i+2)fixture.remove(key)}
                        if(version==7)fixture.getJSONArray("practicePreferences").getJSONObject(0).apply{put("version",1);remove("sound")}
                        val file=BackupCipher.encrypt(fixture.toString().toByteArray(),pass)
                        val dest=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
                        val copy=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
                        try{
                            assertEquals(1,LocalBackup.restore(dest,file,pass))
                            val d=dest.dao()
                            assertEquals(ProfileRow(p,"Histórico","LEFT"),d.profiles().single())
                            assertEquals(1,d.successes(p));assertEquals(listOf("lumos"),d.favorites(p))
                            assertEquals(if(version>=2)1 else 0,d.schoolCredits(p).size)
                            assertEquals(if(version>=3)1 else 0,d.allDuels().size)
                            assertEquals(if(version>=4)1 else 0,d.allAdventures().size)
                            assertEquals(if(version>=5)1 else 0,d.allMiniGames().size)
                            assertEquals(if(version>=6)1 else 0,d.allPersonalSpells().size)
                            assertEquals(if(version>=7)ProfilePracticePreferences(PracticeModality.VOICE,Sensitivity.STRICT,sound=version==7) else ProfilePracticePreferences(),ProfilePracticeRepository.checked(checkNotNull(d.practicePreferences(p))))
                            assertEquals(if(version>=11)listOf("story:library:end_alt") else emptyList<String>(),d.deeds(p).map{it.deed})
                            assertEquals(1,LocalBackup.restore(copy,LocalBackup.export(dest,pass),pass))
                            assertEquals(d.companionFacts(p).first(),copy.dao().companionFacts(p).first())
                            assertEquals(d.allPersonalSpells(),copy.dao().allPersonalSpells())
                            assertEquals(ProfilePracticeRepository.checked(checkNotNull(d.practicePreferences(p))),
                                ProfilePracticeRepository.checked(checkNotNull(copy.dao().practicePreferences(p))))
                        }finally{dest.close();copy.close()}
                    }
                }finally{plain.fill(0)}
            }finally{pass.fill('\u0000');src.close()}
        }
    }
}
