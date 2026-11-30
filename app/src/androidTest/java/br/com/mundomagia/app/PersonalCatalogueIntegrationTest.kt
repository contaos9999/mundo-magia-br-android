package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
@RunWith(AndroidJUnit4::class)
class PersonalCatalogueIntegrationTest{
    @Test fun realRoomProviderAndCatalogueConsumerRespectFlagAndProfile()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        val spell=PersonalSpell(UUID.randomUUID().toString(),p,"Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        try{
            db.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"));db.dao().createProfile(ProfileRow(q,"Outro","LEFT"))
            assertTrue(PersonalSpellStore.save(db,spell,true,true))
            val rows=PersonalCatalogueSource.observe(db,p,true).first()
            assertEquals(listOf(spell),PersonalCatalogue.compose(true,p,"estrela",rows).entries)
            assertTrue(PersonalCatalogue.compose(false,p,"",rows).entries.isEmpty())
            assertTrue(PersonalCatalogue.compose(true,q,"",PersonalCatalogueSource.observe(db,q,true).first()).entries.isEmpty())
            assertFalse(PersonalCatalogue.compose(true,q,"",rows).available)
            assertFalse(PersonalCatalogue.compose(true,p,"",null).available)
            assertNotNull(SpellBook.byId("lumos"))
            // Producer data inconsistent: actual Room row bypasses normal validated insert.
            db.dao().insertPersonalSpell(PersonalSpellRow(UUID.randomUUID().toString(),p,"Dado Inválido","dado invalido","UNKNOWN","DOWN","STAR"))
            val failed=PersonalCatalogueSource.observe(db,p,true).first()
            assertNull(failed)
            assertFalse(PersonalCatalogue.compose(true,p,"",failed).available)
            assertTrue(PersonalCatalogueSource.observe(db,p,false).first()!!.isEmpty())
            assertNotNull(SpellBook.byId("lumos"))
        }finally{db.close()}
        Unit
    }
}
