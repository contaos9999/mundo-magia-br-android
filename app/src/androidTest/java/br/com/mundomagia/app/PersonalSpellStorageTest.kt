package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.security.KeyStore
@RunWith(AndroidJUnit4::class)
class PersonalSpellStorageTest{
    @Test fun authorizationConflictIsolationAndStableBackupId()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val dest=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        val pass="senha teste personalizada".toCharArray()
        val spell=PersonalSpell(UUID.randomUUID().toString(),p,"Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        try{
            db.dao().createProfile(ProfileRow(p,"Perfil A","RIGHT"));db.dao().createProfile(ProfileRow(q,"Perfil B","LEFT"))
            assertFalse(PersonalSpellStore.save(db,spell,false,true))
            assertFalse(PersonalSpellStore.save(db,spell,true,false))
            assertFalse(PersonalSpellStore.save(db,spell.copy(name="Lumoz"),true,true))
            assertTrue(PersonalSpellStore.save(db,spell,true,true))
            assertFalse(PersonalSpellStore.save(db,spell.copy(id=UUID.randomUUID().toString(),name="Flor Serena"),true,true))
            assertTrue(db.dao().personalSpells(q).isEmpty())
            assertEquals(spell,PersonalSpellStore.checked(db.dao().personalSpells(p).single()))
            assertEquals(2,LocalBackup.restore(dest,LocalBackup.export(db,pass),pass))
            assertEquals(spell,PersonalSpellStore.checked(dest.dao().personalSpells(p).single()))
            assertTrue(dest.dao().personalSpells(q).isEmpty())
        }finally{pass.fill('\u0000');db.close();dest.close()}
        Unit
    }
    @Test fun actualEnrollmentRecognizesGesturesAndRequiresPinBeforeStableStorage()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val dest=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val ns="personal-enrollment-"+UUID.randomUUID()
        val vault=ParentPinVault(ctx,ns)
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        val spell=PersonalSpell(UUID.randomUUID().toString(),p,"Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        val password="senha de backup teste pessoal".toCharArray()
        try{
            db.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"));db.dao().createProfile(ProfileRow(q,"Outro","LEFT"))
            assertTrue(vault.enroll("123456".toCharArray(),"123456".toCharArray()))
            val now=10000L
            fun practice(draft:PersonalSpell, replaces: PersonalSpell? = null):PersonalEnrollment{
                val run=PersonalEnrollment(draft,now,replaces)
                val cal=MotionCalibrator.calibrate(draft.profileId,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
                for(g in listOf(draft.first,draft.second,draft.first,draft.second)){
                    val recognized=TrajectoryRecognizer.recognize(TrajectoryRecognizer.fixture(g,draft.profileId,now),cal,now,.85)
                    assertTrue(run.submit(recognized,Source.SIMULATED,now,draft.profileId))
                }
                assertTrue(run.complete);return run
            }
            val invalid=practice(spell.copy(name="Lumoz"))
            assertFalse(PersonalSpellStore.enroll(db,invalid,p,vault,"123456".toCharArray(),{now}){true})
            assertFalse(PersonalSpellStore.enroll(db,practice(spell),p,vault,"999999".toCharArray(),{now}){true})
            assertFalse(PersonalSpellStore.enroll(db,PersonalEnrollment(spell,now),p,vault,"123456".toCharArray(),{now}){true})
            assertFalse(PersonalSpellStore.enroll(db,practice(spell),q,vault,"123456".toCharArray(),{now}){true})
            assertFalse(PersonalSpellStore.enroll(db,practice(spell),p,vault,"123456".toCharArray(),{now+120000}){true})
            assertFalse(PersonalSpellStore.enroll(db,practice(spell),p,vault,"123456".toCharArray(),{now}){false})
            assertTrue(db.dao().personalSpells(p).isEmpty())
            val proof=practice(spell)
            assertTrue(PersonalSpellStore.enroll(db,proof,p,vault,"123456".toCharArray(),{now}){true})
            assertFalse(PersonalSpellStore.enroll(db,proof,p,vault,"123456".toCharArray(),{now}){true})
            assertEquals(spell,PersonalSpellStore.checked(db.dao().personalSpells(p).single()))
            assertTrue(db.dao().personalSpells(q).isEmpty())
            assertEquals(2,LocalBackup.restore(dest,LocalBackup.export(db,password),password))
            assertEquals(spell,PersonalSpellStore.checked(dest.dao().personalSpells(p).single()))
            assertTrue(dest.dao().personalSpells(q).isEmpty())

            val edited = spell.copy(name = "Brilho Sereno", effect = PersonalEffect.FLOWER)
            val editProof = practice(edited, spell)
            assertTrue(PersonalSpellStore.enroll(db, editProof, p, vault, "123456".toCharArray(), { now }) { true })
            assertFalse(PersonalSpellStore.enroll(db, editProof, p, vault, "123456".toCharArray(), { now }) { true })
            val stale = practice(spell.copy(effect = PersonalEffect.SHIELD), spell)
            assertFalse(PersonalSpellStore.enroll(db, stale, p, vault, "123456".toCharArray(), { now }) { true })
            assertEquals(edited, PersonalSpellStore.checked(db.dao().personalSpells(p).single()))
            assertFalse(PersonalSpellStore.revoke(db, spell, p, vault, "123456".toCharArray()) { true })
            assertFalse(PersonalSpellStore.revoke(db, edited, q, vault, "123456".toCharArray()) { true })
            assertFalse(PersonalSpellStore.revoke(db, edited, p, vault, "999999".toCharArray()) { true })
            assertTrue(PersonalSpellStore.revoke(db, edited, p, vault, "123456".toCharArray()) { true })
            assertTrue(db.dao().personalSpells(p).isEmpty())
            assertFalse(PersonalSpellStore.enroll(db, practice(edited, edited), p, vault, "123456".toCharArray(), { now }) { true })
        }finally{
            password.fill('\u0000');db.close();dest.close();ctx.deleteSharedPreferences(ns)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$ns")}
        }
        Unit
    }

}
