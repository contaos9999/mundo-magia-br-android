package br.com.mundomagia.app
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OfflineMaterialTest{
    @Test fun catalogueAccentedSearchFavoritesPersistAndRemainIsolated()=runBlocking{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="catalogue-"+UUID.randomUUID()+".db"
        fun open()=Room.databaseBuilder(context,LocalDatabase::class.java,name).build()
        var db=open()
        val a=UUID.randomUUID().toString();val b=UUID.randomUUID().toString()
        try{
            db.dao().createProfile(ProfileRow(a,"Aprendiz","LEFT"));db.dao().createProfile(ProfileRow(b,"Outro","RIGHT"))
            val result=SpellBook.search("Lúmos")
            assertEquals(SpellBook.search("lumos"),result)
            assertEquals(setOf("lumos", "lumos_maxima", "lumos_solem"), result.map { it.id }.toSet())
            val lumos = result.single { it.id == "lumos" }
            db.dao().addFavorite(FavoriteRow(a,lumos.id));db.dao().addFavorite(FavoriteRow(b,"nox"))
            db.close();db=open()
            assertEquals(setOf("lumos"),ProfileSnapshots.load(db,a).favorites)
            assertEquals(setOf("nox"),ProfileSnapshots.load(db,b).favorites)
            assertEquals(setOf("lumos"),ProfileSnapshots.load(db,a).favorites)
            assertEquals(1,db.dao().removeFavorite(a,"lumos"))
            assertTrue(ProfileSnapshots.load(db,a).favorites.isEmpty())
            assertEquals(setOf("nox"),ProfileSnapshots.load(db,b).favorites)
        }finally{db.close();context.deleteDatabase(name)}
        Unit
    }
    @Test fun simulatedGestureThroughRealPolicyAndFakeEffectPort(){
        val at=10000L
        val profile="simulation"
        val cal=MotionCalibrator.calibrate(profile,Source.SIMULATED,TrajectoryRecognizer.stillFixture(at))
        val fake=SimulatedWand();val policy=SessionPolicy()
        for(g in LabGesture.entries){
            val session="test-"+g.name
            policy.start(session)
            val candidate=TrajectoryRecognizer.recognize(TrajectoryRecognizer.fixture(g,profile,at),cal,at,.85)
            assertEquals(g.id,candidate.spellId)
            val event=SpellConfirmed(Envelope(sessionId=session,profileId=profile,source=Source.SIMULATED,monotonicTimeMs=at),g.id,candidate.confidence,br.com.mundomagia.domain.Context.LAB)
            val intent=EffectIntent(event,Capability.LED,40,1000)
            assertTrue(policy.allowSimulation(intent,at))
            assertTrue(fake.render(intent));assertEquals(intent,fake.lastEffect)
            assertFalse(policy.allowSimulation(intent,at))
            policy.stop();fake.stop();assertNull(fake.lastEffect)
            assertFalse(policy.allowSimulation(intent,at))
        }
    }
}
