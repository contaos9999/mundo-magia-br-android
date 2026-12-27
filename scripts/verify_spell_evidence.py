#!/usr/bin/env python3
"""Independent consistency checks for the existing 62-sound material report.

This does not establish physical acoustic onset or trusted execution provenance.
The caller must obtain original logs independently and authenticate the candidate.
"""
import hashlib
import math
from pathlib import Path
import re
import statistics

from reconcile_opencaster_inventory import canonical_names
from run_opencaster_material import parse_instrumentation, require

CLASS = "br.com.mundomagia.app.PrivateSpellAudioMaterialTest"
METHOD = "all62ApprovedRecordingsFollowValidatedLocalGestureExactlyOnceOffline"
TAG = "MMBR62_PRIVATE"
CANONICAL_BLOB = "173fcdbfd97e0a7fe881d7d517c9b0a8c058f8a6"
ROW = re.compile(r"spell_id=([a-z_]+) request_ms=(\d{1,8}) media_progress_ms=(\d{1,8}) completed=true")
PAIR = "successive_short_pair_completed=2 long_pair_expired=1 first_preserved=true"
# V3U keeps accepted confirmations queued, so the long pair completes instead of
# expiring. Only that exact (head, base, tree) reports the other line.
V3U_PAIR = "successive_short_pair_completed=2 long_pair_completed=2 first_preserved=true"
PAIRS = {
    ("c026d5352cde35d6463f345bf8329a585077edb3", "283551d99bb409675b5c24bc47a6bb3d7792074b",
     "fb721d8fa8edebf904136c6c23da6cf26a56a98f"): V3U_PAIR,
}


def pair_for(head, base, tree):
    """The serial playback line the candidate with this identity must report."""
    return PAIRS.get((head, base, tree), PAIR)
SUMMARY = re.compile(r"(media_progress_proxy|start_request_proxy) count=62 median_ms=(\d{1,8}(?:\.\d+)?) p95_ms=(\d{1,8}) (acoustic_onset_claim|physical_claim)=false")


def trusted_ids(path=None):
    path = Path(path) if path is not None else Path(__file__).resolve().parents[1] / "matrizes/catalogue62-1/adjudicacao_individual_62.csv"
    require(path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= 1024 * 1024, "Missing canonical catalogue")
    raw = path.read_bytes()
    blob = hashlib.sha1(b"blob " + str(len(raw)).encode() + b"\0" + raw, usedforsecurity=False).hexdigest()
    require(blob == CANONICAL_BLOB, "Canonical catalogue changed; independent review required")
    return set(canonical_names(path))


def verify_spell_logs(instrumentation, metrics, ids, pair=PAIR):
    require(isinstance(ids, (set, frozenset)) and len(ids) == 62 and all(re.fullmatch(r"[a-z_]+", i) for i in ids), "Canonical ID set is incomplete")
    require(0 < len(instrumentation) <= 8 * 1024 * 1024 and 0 < len(metrics) <= 8 * 1024 * 1024, "Log size invalid")
    text = instrumentation.decode("utf-8", errors="strict")
    parse_instrumentation(text, CLASS, METHOD)
    require(len(re.findall(r"\bOK \(1 test\)", text)) == 1, "Missing final test summary")
    rows, summaries, pairs = {}, {}, 0
    for line in metrics.decode("utf-8", errors="strict").splitlines():
        markers = [m for m in ("spell_id=", "successive_short_pair_completed=", "media_progress_proxy ", "start_request_proxy ") if m in line]
        if not markers:
            continue
        require(len(markers) == 1, "Ambiguous spell metric")
        prefix, marker, suffix = line.partition(markers[0])
        require(not prefix or TAG in prefix, "Unexpected spell metric tag")
        msg = marker + suffix
        if marker == "spell_id=":
            match = ROW.fullmatch(msg)
            require(match is not None, "Malformed or unfinished spell result")
            ident, requested, progress = match.groups()
            requested, progress = int(requested), int(progress)
            require(ident in ids and ident not in rows and requested <= progress, "Unexpected, repeated or invalid spell timing")
            rows[ident] = (requested, progress)
        elif marker == "successive_short_pair_completed=":
            require(msg == pair and pairs == 0, "Missing or duplicate serial playback proof")
            pairs += 1
        else:
            match = SUMMARY.fullmatch(msg)
            require(match is not None, "Malformed latency summary")
            kind, median, p95, claim = match.groups()
            require(kind not in summaries and claim == ("physical_claim" if kind == "start_request_proxy" else "acoustic_onset_claim"), "Unexpected latency summary")
            summaries[kind] = (float(median), int(p95))
    require(set(rows) == ids and pairs == 1 and set(summaries) == {"start_request_proxy", "media_progress_proxy"}, "Incomplete 62-sound material evidence")
    computed = {}
    for index, kind in enumerate(("start_request_proxy", "media_progress_proxy")):
        values = sorted(row[index] for row in rows.values())
        expected = (statistics.median(values), values[math.ceil(.95 * len(values)) - 1])
        require(summaries[kind] == expected, "Latency summary differs from original observations")
        computed[kind] = expected
    median, p95 = computed["start_request_proxy"]
    require(median <= 100 and p95 <= 200, "Canonical start-request latency exceeded")
    return {"count": len(rows), "median_ms": median, "p95_ms": p95, "physical_claim": False}
