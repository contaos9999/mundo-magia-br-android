import unittest
from verify_spell_evidence import CLASS, METHOD, PAIR, PAIRS, TAG, V3U_PAIR, pair_for, verify_spell_logs, trusted_ids
from pathlib import Path
import tempfile

# Test-only identifiers; production uses the pinned canonical CSV.
IDS = {"fixture_" + chr(97 + i // 26) + chr(97 + i % 26) for i in range(62)}


def fixture(ids=IDS):
    bundle = f"INSTRUMENTATION_STATUS: class={CLASS}\nINSTRUMENTATION_STATUS: test={METHOD}\nINSTRUMENTATION_STATUS: numtests=1\n"
    raw = (bundle + "INSTRUMENTATION_STATUS_CODE: 1\n" + bundle + "INSTRUMENTATION_STATUS_CODE: 0\nINSTRUMENTATION_RESULT: stream=\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n").encode()
    lines = [f"spell_id={ident} request_ms=20 media_progress_ms=50 completed=true" for ident in sorted(ids)]
    lines += [PAIR, "media_progress_proxy count=62 median_ms=50.0 p95_ms=50 acoustic_onset_claim=false", "start_request_proxy count=62 median_ms=20.0 p95_ms=20 physical_claim=false"]
    return raw, "\n".join(f"12-12 10:00:00.000 123 123 I {TAG}: {line}" for line in lines).encode()


class SpellEvidenceTest(unittest.TestCase):
    def test_complete_consistent_logs(self):
        raw, metrics = fixture()
        self.assertEqual({"count":62,"median_ms":20.0,"p95_ms":20,"physical_claim":False}, verify_spell_logs(raw, metrics, IDS))

    def test_incomplete_repeated_unknown_or_unfinished_sound(self):
        raw, metrics = fixture()
        first = metrics.splitlines()[0]
        for altered in (b"\n".join(metrics.splitlines()[1:]), metrics+b"\n"+first,
                        metrics.replace(b"fixture_aa", b"unknown"), metrics.replace(b"completed=true", b"completed=false", 1),
                        metrics.replace(b"media_progress_ms=50", b"media_progress_ms=10", 1)):
            with self.subTest(altered=altered[:100]), self.assertRaises(ValueError):
                verify_spell_logs(raw, altered, IDS)

    def test_exact_method_and_success_sequence(self):
        raw, metrics = fixture()
        for altered in (raw.replace(METHOD.encode(), b"other"), raw.replace(b"STATUS_CODE: 0",b"STATUS_CODE: -2"),
                        raw.replace(b"OK (1 test)", b"OK (2 tests)"), raw+b"\nFAILURES!!!"):
            with self.assertRaises(ValueError): verify_spell_logs(altered, metrics, IDS)

    def test_serial_pair_and_summary_are_not_optional(self):
        raw, metrics = fixture()
        for altered in (metrics.replace(PAIR.encode(), b"missing"), metrics+b"\n"+PAIR.encode(),
                        metrics.replace(b"median_ms=20.0", b"median_ms=21.0"), metrics.replace(b"physical_claim=false",b"physical_claim=true"),
                        metrics.replace(b"start_request_proxy count=62", b"start_request_proxy count=61")):
            with self.assertRaises(ValueError): verify_spell_logs(raw, altered, IDS)

    def test_serial_pair_line_is_bound_to_the_exact_identity(self):
        raw, metrics = fixture()
        (identity,) = PAIRS
        self.assertEqual(V3U_PAIR, pair_for(*identity))
        for index in range(3):
            other = tuple("0" * 40 if i == index else value for i, value in enumerate(identity))
            self.assertEqual(PAIR, pair_for(*other))
        queued = metrics.replace(PAIR.encode(), V3U_PAIR.encode())
        self.assertEqual(62, verify_spell_logs(raw, queued, IDS, V3U_PAIR)["count"])
        for logs, pair in ((queued, PAIR), (metrics, V3U_PAIR)):
            with self.assertRaisesRegex(ValueError, "serial playback"):
                verify_spell_logs(raw, logs, IDS, pair)

    def test_consistent_but_slow_observations_fail(self):
        raw, metrics = fixture()
        metrics=metrics.replace(b"request_ms=20",b"request_ms=201").replace(b"media_progress_ms=50",b"media_progress_ms=250").replace(b"median_ms=20.0 p95_ms=20",b"median_ms=201.0 p95_ms=201").replace(b"median_ms=50.0 p95_ms=50",b"median_ms=250.0 p95_ms=250")
        with self.assertRaisesRegex(ValueError, "latency exceeded"): verify_spell_logs(raw, metrics, IDS)

    def test_untrusted_catalogue_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/"catalogue.csv";path.write_text("ID;Nome\nfoo;Foo\n")
            with self.assertRaisesRegex(ValueError,"catalogue changed"): trusted_ids(path)
            with self.assertRaises(ValueError): trusted_ids(path.parent/"missing")

if __name__ == "__main__": unittest.main()
