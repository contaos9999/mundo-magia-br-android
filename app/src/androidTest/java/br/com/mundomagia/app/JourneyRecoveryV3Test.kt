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
class JourneyRecoveryV3Test {
    @Test fun addOnlyRecoveryIsIdempotentAndRejectsDivergenceAtomically()=runBlocking {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val from=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val to=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val p=UUID.randomUUID().toString();val profile=ProfileRow(p,"Aprendiz","RIGHT","gryffindor")
        val pass="senha isolada de teste".toCharArray()
        try{
            from.dao().createProfile(profile);to.dao().createProfile(profile)
            val attempt=PracticeRow(UUID.randomUUID().toString(),p,LabGesture.UP.id,true,true,1)
            from.dao().recordAttempt(attempt);from.dao().addFavorite(FavoriteRow(p,"lumos"))
            val archive=LocalBackup.export(from,pass)
            assertTrue(runCatching{LocalBackup.restore(to,archive,pass)}.isFailure)
            assertEquals(1,LocalBackup.restore(to,archive,pass,recoverMissing=true))
            assertEquals(1,LocalBackup.restore(to,archive,pass,recoverMissing=true))
            assertEquals(listOf(attempt),to.dao().allAttempts());assertEquals(listOf("lumos"),to.dao().favorites(p))
            from.dao().addFavorite(FavoriteRow(p,"nox"));from.dao().updateProfile(profile.copy(nickname="Outro"))
            val conflicting=LocalBackup.export(from,pass)
            assertTrue(runCatching{LocalBackup.restore(to,conflicting,pass,recoverMissing=true)}.isFailure)
            assertEquals(listOf(profile),to.dao().profiles());assertEquals(listOf("lumos"),to.dao().favorites(p))
        }finally{pass.fill('\u0000');from.close();to.close()}
        Unit
    }
}
