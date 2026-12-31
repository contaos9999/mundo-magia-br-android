package br.com.mundomagia.domain

import kotlin.test.*

class AppClosingTest {
    private val own = "br.com.mundomagia.app"

    @Test fun theNoteKeepsTheKindAndThePlaceAndNeverTheMessage() {
        val root = IllegalStateException("chave=segredo do Pedro")
        root.stackTrace = arrayOf(StackTraceElement("java.util.List", "get", "List.java", 9), StackTraceElement("$own.SchoolPanel", "go", "SchoolPanel.kt", 41))
        val note = CrashNote.of(RuntimeException("Pedro", root), 5_000, own)
        assertEquals("java.lang.IllegalStateException", note.error)
        assertEquals(listOf("SchoolPanel.go:41"), note.place)
        assertFalse(note.encode().contains("Pedro") || note.encode().contains("segredo"))
        assertEquals(note, CrashNote.decode(note.encode()))
        for (bad in listOf("", "x\ny", "0\nerro", "12\n")) assertNull(CrashNote.decode(bad))
    }

    @Test fun aLoopOfCausesStillEnds() {
        val a = RuntimeException("a"); val b = RuntimeException("b", a); a.initCause(b)
        assertEquals("java.lang.RuntimeException", CrashNote.of(a, 1, own).error)
    }

    @Test fun theErrorOfTheAppJoinsTheRecordOfAndroid() {
        val note = CrashNote(10_000, "java.lang.Error", listOf("A.b:1"))
        val joined = AppClosings.merge(listOf(AppClosingReason.FROZEN to 90_000L, AppClosingReason.ERROR to 10_400L), note)
        assertEquals(listOf(AppClosingReason.FROZEN, AppClosingReason.ERROR), joined.map { it.reason })
        assertNull(joined[0].error)
        assertEquals("java.lang.Error", joined[1].error)
        val alone = AppClosings.merge(listOf(AppClosingReason.ERROR to 500_000L), note)
        assertEquals(listOf(null, "java.lang.Error"), alone.map { it.error })
        assertEquals(AppClosing.MAX, AppClosings.merge(List(9) { AppClosingReason.MEMORY to it.toLong() }, null).size)
    }

    @Test fun textThatIsNotCodeIsLeftOut() {
        val row = AppClosing.create(AppClosingReason.ERROR, -4, "Erro do Pedro", listOf("A.b:1", "casa do Pedro:2", "A.b"))
        assertEquals(0, row.at); assertNull(row.error); assertEquals(listOf("A.b:1"), row.place)
    }
}
