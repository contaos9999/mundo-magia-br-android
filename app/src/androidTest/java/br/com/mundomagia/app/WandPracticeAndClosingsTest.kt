package br.com.mundomagia.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WandPracticeAndClosingsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun theWandEarnsTheSameStarsMedalAndBackupAsTheFinger() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
        val authority = ProtectedSessionAuthority { 1_000L }
        val child = ProfileRow(UUID.randomUUID().toString(), "Aprendiz", "RIGHT")
        try {
            db.dao().createProfile(child)
            authority.bindProfile(child.id)
            val security = authority.securityContext()
            val spell = listOf(LabGesture.UP, LabGesture.CIRCLE, LabGesture.UP)
            assertTrue(ProfileSnapshots.recordWandAuthorized(db, spell, "one", authority, security))
            // The same spell is never counted twice, and an old context never counts.
            assertFalse(ProfileSnapshots.recordWandAuthorized(db, spell, "one", authority, security))
            assertFalse(ProfileSnapshots.recordWandAuthorized(db, emptyList(), "none", authority, security))
            authority.bindProfile("other")
            assertFalse(ProfileSnapshots.recordWandAuthorized(db, spell, "two", authority, security))

            val rows = db.dao().recentPractice(child.id)
            assertEquals(3, rows.size)
            assertTrue(rows.all { it.accepted && !it.simulated })
            assertEquals(mapOf("UP" to 2, "CIRCLE" to 1).mapKeys { LabGesture.valueOf(it.key).id }, db.dao().successesByMovement(child.id).associate { it.gestureId to it.total })
            val facts = checkNotNull(db.dao().companionFacts(child.id).first())
            assertEquals(3, facts.acceptedPractices)
            assertTrue(CompanionRewards.evaluate(facts).medals.any { it.id == "practice.first" })
        } finally { db.close(); authority.revokeAll() }
    }

    @Test fun anUnwantedEndIsKeptWithoutItsMessageAndGoesInTheReport() {
        val file = java.io.File(context.noBackupFilesDir, "last_crash.txt")
        val before = file.takeIf { it.isFile }?.readBytes()
        try {
            CrashNotes.write(context, IllegalStateException("segredo do Pedro"), 1_700_000_000_000)
            assertFalse(file.readText().contains("Pedro"))
            val closing = CrashNotes.read(context).single { it.at == 1_700_000_000_000 }
            assertEquals("java.lang.IllegalStateException", closing.error)
            assertTrue(closing.place.first().startsWith("WandPracticeAndClosingsTest."))
            val report = DiagnosticReport.create(DiagnosticMode.PHYSICAL_LAB, 35, null, false, null, null, null, null, closings = listOf(closing))
            val raw = DiagnosticEnvelope.encode(report)
            assertTrue(DiagnosticEnvelope.verify(raw))
            val row = JSONObject(JSONObject(raw).getString("payloadJson")).getJSONObject("report").getJSONArray("closings").getJSONObject(0)
            assertEquals("ERROR", row.getString("reason"))
            // The largest report still fits.
            val large = AppClosing.create(AppClosingReason.ERROR, Long.MAX_VALUE, "a".repeat(120), List(6) { "b".repeat(140) + ":999999" })
            assertTrue(DiagnosticEnvelope.verify(DiagnosticEnvelope.encode(DiagnosticReport.create(DiagnosticMode.PHYSICAL_LAB, 35, CasterKind.WAND, true, 1, "1.2.3", 1, 1,
                closings = AppClosings.merge(List(5) { AppClosingReason.NATIVE_ERROR to Long.MAX_VALUE }, null).drop(1) + large))))
        } finally { if (before == null) file.delete() else file.writeBytes(before) }
    }
}
