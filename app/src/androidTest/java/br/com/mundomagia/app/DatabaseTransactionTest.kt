package br.com.mundomagia.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTransactionTest {
    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<android.content.Context>(), LocalDatabase::class.java).build()
    private fun row() = ProfileRow(UUID.randomUUID().toString(), "Aprendiz", "RIGHT")

    @After fun close() = db.close()

    @Test fun nestedTransactionsFromTheScreenFinishAndKeepEverything() = runBlocking {
        val rows = List(3) { row() }
        withTimeout(10_000) {
            withContext(Dispatchers.Main) {
                db.withTransaction {
                    db.dao().createProfile(rows[0])
                    db.withTransaction { db.withTransaction { db.dao().createProfile(rows[1]) } }
                    db.dao().createProfile(rows[2])
                }
            }
        }
        assertEquals(rows.map { it.id }.toSet(), db.dao().profiles().map { it.id }.toSet())
    }

    @Test fun aFailureInsideTheInnerTransactionUndoesEverything() = runBlocking<Unit> {
        assertFailsWith<IllegalStateException> {
            withTimeout(10_000) {
                withContext(Dispatchers.Main) {
                    db.withTransaction {
                        db.dao().createProfile(row())
                        db.withTransaction { db.dao().createProfile(row()); error("falha simulada") }
                    }
                }
            }
        }
        assertEquals(emptyList(), db.dao().profiles())
    }
}
