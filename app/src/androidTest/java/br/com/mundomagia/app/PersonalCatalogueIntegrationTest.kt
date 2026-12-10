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
    @Test fun realRoomModelsAndVocabularyRespectOptionalFlagAndProviderFailure()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        val spell=PersonalSpell(UUID.randomUUID().toString(),p,"Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        try{
            db.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"));db.dao().createProfile(ProfileRow(q,"Outro","LEFT"))
            assertTrue(PersonalSpellStore.save(db,spell,true,true))
            val rows=PersonalCatalogueSource.observe(db,p,true).first()
            assertEquals(spell,PersonalModelPort.voice(true,p,rows,"Éstrela Serena",.99f))
            assertNull(PersonalModelPort.voice(false,p,rows,spell.name,.99f))
            assertNull(PersonalModelPort.open(false,p,rows,spell.id,PersonalMode.BOTH,100))
            assertNull(PersonalModelPort.open(true,q,rows,spell.id,PersonalMode.BOTH,100))
            assertNull(PersonalModelPort.voice(true,q,rows,spell.name,.99f))
            for(word in listOf("Lumos","Nox","Estrela","Estrela Seren")){
                assertNull(PersonalModelPort.voice(true,p,rows,word,.99f))
            }
            assertNull(PersonalModelPort.voice(true,p,rows,spell.name,.89f))
            val session=checkNotNull(PersonalModelPort.open(true,p,rows,spell.id,PersonalMode.BOTH,100))
            assertNull(session.voice(PersonalModelPort.voice(true,p,rows,spell.name,.99f),101,p,false))
            assertNull(session.touch(Candidate(LabGesture.UP.id,.95,"fixture"),Source.SIMULATED,102,p,false))
            assertEquals(PersonalVirtualConfirmation(spell.id,spell.effect),session.touch(Candidate(LabGesture.CIRCLE.id,.95,"fixture"),Source.SIMULATED,103,p,false))
            assertNull(session.voice(spell,104,p,false))
            val disabled=PersonalCatalogueSource.observe(db,p,false).first()
            assertNull(PersonalModelPort.open(false,p,disabled,spell.id,PersonalMode.TOUCH,100))
            // Real Room producer corrupt/unsupported row; neither consumer may register it.
            db.dao().insertPersonalSpell(PersonalSpellRow(UUID.randomUUID().toString(),p,"Lumoz","lumoz","DOWN","LEFT","FLOWER"))
            val unavailable=PersonalCatalogueSource.observe(db,p,true).first()
            assertNull(unavailable)
            assertNull(PersonalModelPort.open(true,p,unavailable,spell.id,PersonalMode.BOTH,100))
            assertNull(PersonalModelPort.voice(true,p,unavailable,spell.name,.99f))
            assertNotNull(SpellBook.byId("lumos"))
            assertFalse(SceneSpellPolicy.supported.contains(spell.id))
        }finally{db.close()}
        Unit
    }

    @Test fun catalogue62DormantPersonalAndRetiredFavoritesSurviveBackupWithoutBlockingValidPersonalScene()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val source=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val restored=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString()
        val dormant=PersonalSpell(UUID.randomUUID().toString(),p,"Glacius",LabGesture.UP,LabGesture.LEFT,PersonalEffect.STAR)
        val valid=PersonalSpell(UUID.randomUUID().toString(),p,"Estrela Azul",LabGesture.RIGHT,LabGesture.CIRCLE,PersonalEffect.STAR)
        val password="catalogue62-migration-fixture"
        val retired=CanonicalSpell62.retiredIds
        val authority=ProtectedSessionAuthority { 100L }
        authority.bindProfile(p)
        val securityContext=authority.securityContext()
        try{
            source.dao().createProfile(ProfileRow(p,"Aprendiz","RIGHT"))
            // Historical fixture: direct insertion represents a previously accepted stored row.
            source.dao().insertPersonalSpell(PersonalSpellStore.row(dormant))
            assertTrue(PersonalSpellStore.save(source,valid,true,true))
            assertEquals(20,retired.size)
            for(id in retired){
                val favorite=FavoriteRow(p,id)
                assertFalse(id,ProfileSnapshots.favoriteAuthorized(source,favorite,false,authority,securityContext))
                assertTrue(id,source.dao().addFavorite(favorite)!=-1L)
            }
            assertTrue(ProfileSnapshots.favoriteAuthorized(source,FavoriteRow(p,"lumos"),false,authority,securityContext))
            assertTrue(PersonalSpellStore.validRows(source.dao().personalSpells(p)))
            assertFalse(PersonalSpellRules.valid(dormant,listOf(dormant,valid)))
            assertNull(PersonalResidentialAssociation.reference(dormant))
            assertEquals(listOf(valid),PersonalCatalogueSource.current(source,p))
            assertEquals(listOf(valid),PersonalCatalogueSource.observe(source,p,true).first())
            assertEquals(setOf(dormant,valid),PersonalCatalogueSource.observe(source,p,true,activeOnly=false).first()!!.toSet())
            val archive=LocalBackup.export(source,password.toCharArray())
            assertEquals(1,LocalBackup.restore(restored,archive,password.toCharArray()))
            assertEquals(setOf(dormant,valid),restored.dao().personalSpells(p).map(PersonalSpellStore::checked).toSet())
            assertEquals(listOf(valid),PersonalCatalogueSource.current(restored,p))
            assertEquals(listOf(valid),PersonalResidentialAssociation.eligible(true,p,PersonalCatalogueSource.current(restored,p)))
            val scene=ResidentialScene("Cena válida",SceneProvider.HA,"https://192.168.10.50:8123",
                listOf(ResidentialStep("light.fixture",true)),SceneWindow(0,1439,"UTC"),
                PersonalResidentialAssociation.reference(valid),UUID.randomUUID().toString(),1,p)
            assertTrue(PersonalResidentialAssociation.matches(scene,valid,true,PersonalCatalogueSource.current(restored,p)))
            assertEquals(retired+"lumos",restored.dao().allFavorites().map{it.spellId}.toSet())
            val snapshot=checkNotNull(ProfileSnapshots.loadAuthorized(restored,p,authority,securityContext))
            assertEquals(setOf("lumos"),snapshot.favorites)
            for(id in retired){
                assertNull(id,CatalogueGuides.deliver(id))
                assertNull(id,GestureSpellSession.official(authority,securityContext,Source.SIMULATED,100L,.85,setOf(id)))
            }
        }finally{source.close();restored.close()}
        Unit
    }

}
