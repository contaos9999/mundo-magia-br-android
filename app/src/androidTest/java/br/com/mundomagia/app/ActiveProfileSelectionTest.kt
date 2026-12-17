package br.com.mundomagia.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.ProtectedSessionAuthority
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ActiveProfileSelectionTest {
    @Test fun persistsOnlyAnExistingProfileAndNeverRestoresAGrant()=runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="active_profile_test_"+UUID.randomUUID()
        val prefs=context.getSharedPreferences(name,Context.MODE_PRIVATE)
        val db=Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()
        try {
            val first=UUID.randomUUID().toString()
            val second=UUID.randomUUID().toString()
            db.dao().createProfile(ProfileRow(first,"Primeiro","RIGHT"))
            db.dao().createProfile(ProfileRow(second,"Segundo","LEFT"))
            val store=ActiveProfileSelection(prefs)
            assertNull(store.restore(db))
            store.save(first)
            assertEquals(first,ActiveProfileSelection(context.getSharedPreferences(name,Context.MODE_PRIVATE)).restore(db))
            store.save(second)
            assertEquals(second,ActiveProfileSelection(prefs).restore(db))
            val fresh=ProtectedSessionAuthority{100L}
            assertNull(fresh.securityContext().profileId)
            store.save(UUID.randomUUID().toString())
            assertNull(ActiveProfileSelection(prefs).restore(db))
            store.save(null)
            assertNull(ActiveProfileSelection(prefs).restore(db))
        }finally{db.close();context.deleteSharedPreferences(name)}
        Unit
    }
}
