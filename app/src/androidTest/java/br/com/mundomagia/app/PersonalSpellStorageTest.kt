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
}
