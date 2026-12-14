package br.com.mundomagia.domain

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PtBrNegativeCorpusTest {
    @Test fun everydayBrazilianPortugueseTranscriptsNeverResolveToSpells() {
        val input = System.getenv("MMB_PT_BR_NEGATIVE_CORPUS")
        assumeTrue("The public corpus is downloaded by its dedicated laboratory", input != null)
        val transcriptRows = File(checkNotNull(input)).useLines { lines ->
            lines.map { row ->
                val columns = row.split('\t')
                require(columns.size >= 4 && columns[0].toIntOrNull() != null)
                columns[2].trim()
            }.filter { it.isNotBlank() }.toCollection(linkedSetOf())
        }
        assertTrue(transcriptRows.size >= 100, "Corpus incomplete")
        val personal = listOf(
            PersonalSpell("serena", "corpus", "Estrela Serena", LabGesture.UP, LabGesture.CIRCLE, PersonalEffect.STAR),
            PersonalSpell("flor", "corpus", "Flor do Amanhecer", LabGesture.DOWN, LabGesture.ZIGZAG, PersonalEffect.FLOWER),
        )
        // Worst-case provider score for lexical filtering. This is not a voice confidence measurement.
        val canonicalHits = transcriptRows.count { ClosedVocabulary.match(it, 1f) != null }
        val personalHits = transcriptRows.count { PersonalModelPort.voice(true, "corpus", personal, it, 1f) != null }
        println("FLEURS pt_br test: ${transcriptRows.size} distinct gold transcriptions, canonical hits=$canonicalHits, personal hits=$personalHits")
        assertEquals(0, canonicalHits)
        assertEquals(0, personalHits)
    }
}
