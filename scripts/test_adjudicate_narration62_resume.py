import unittest

from adjudicate_narration62_resume import adjudicate

HEADER = "MMBR62 retomada seletiva API 37; package=br.com.mundomagia.app.homolog62.resume"
A, B, C = "a" * 64, "b" * 64, "c" * 64
INHERITED = f"NARRACAO_HERDADA {A} OK_REPORTADO"
COMPLETED = f"NARRACAO {B} OK_SALVO_LOCAL"


class ResumeReportTest(unittest.TestCase):
    def parse(self, *lines):
        return adjudicate("\n".join((HEADER, *lines)), {A, B, C}, {A}, {B})

    def test_partial_report_preserves_inherited_and_saved_progress(self):
        result = self.parse(INHERITED, COMPLETED, "INTERROMPIDO_COM_PROGRESSO_SALVO")
        self.assertEqual(result["reported_inherited_count"], 1)
        self.assertEqual(result["reported_resumed_count"], 1)
        self.assertEqual(result["missing_playback_keys"], [C])
        self.assertEqual(result["missing_review_keys"], [B])
        self.assertFalse(result["certified"])

    def test_all_playback_does_not_approve_flagged_review(self):
        result = self.parse(INHERITED, COMPLETED, f"NARRACAO {C} OK", f"REVISAO {B} REVISAR")
        self.assertTrue(result["playback_complete"])
        self.assertFalse(result["editorial_review_complete_and_accepted"])
        self.assertEqual(result["review_correction_keys"], [B])

    def test_rejects_duplicates_overlapping_counts_and_unplayed_reviews(self):
        for rows in ((INHERITED, COMPLETED, COMPLETED),
                     (INHERITED, f"NARRACAO {A} OK"),
                     (INHERITED, f"REVISAO {B} OK"),
                     (INHERITED, COMPLETED, "NARRACOES_DIGITAIS_CONSOLIDADAS=275/275")):
            with self.subTest(rows=rows), self.assertRaises(ValueError):
                self.parse(*rows)
