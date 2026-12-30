package br.com.mundomagia.app

import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A transaction opened by a screen that pauses for something else, as the reading of old preferences does. */
@RunWith(AndroidJUnit4::class)
class ScreenTransactionTest {
    @get:Rule val compose = screenRule()
    private val db = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<android.content.Context>(), LocalDatabase::class.java).build()
    private fun row() = ProfileRow(UUID.randomUUID().toString(), "Aprendiz", "RIGHT")

    @After fun close() = db.close()

    @Test fun aPauseInsideTheTransactionComesBackToItsOwnThread() {
        val rows = List(6) { row() }
        val threads = java.util.Collections.synchronizedSet(mutableSetOf<Long>())
        compose.setContent {
            var done by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                db.withTransaction {
                    for (row in rows) {
                        threads += Thread.currentThread().id
                        withContext(Dispatchers.IO) { delay(20) }
                        threads += Thread.currentThread().id
                        db.withTransaction { db.dao().createProfile(row) }
                    }
                }
                done = true
            }
            Text(if (done) "Pronto" else "Gravando")
        }
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Pronto")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, threads.size)
        assertEquals(rows.map { it.id }.toSet(), runBlocking { db.dao().profiles() }.map { it.id }.toSet())
    }
}
