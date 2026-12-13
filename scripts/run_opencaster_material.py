#!/usr/bin/env python3
"""Private supplemental stage for the existing media producer, not a signed receipt."""
import hashlib
from private_execution_boundary import private_execution_allowed
import os
from pathlib import Path
import re
import subprocess

PACKAGE = "br.com.mundomagia.app"
TEST = PACKAGE + ".test"
METHOD = "importAuthenticatedPackOfflineAndInspectEveryRoutedMedia"
CLASS = PACKAGE + ".OpenCasterMediaMaterialTest"
TAG = "MMBR_OPENCASTER_PRIVATE"
HEX = re.compile(r"[0-9a-f]{64}")
METRIC = re.compile(r"archive_sha256=([0-9a-f]{64}) entries=(\d+) media=(\d+) metadata=(\d+) video_samples=(\d+) audio_samples=(\d+) elapsed_ms=(\d+)")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def parse_instrumentation(text, expected_class=CLASS, expected_method=METHOD):
    # Associate identities with status bundles instead of accepting substrings
    # anywhere in the transcript. This is consistency checking, not provenance.
    statuses, result, bundle = [], [], {}
    for line in text.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, sep, value = line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
            if key in ("class", "test", "numtests", "current"):
                require(not result and sep and key not in bundle, "Identidade de método ambígua")
                bundle[key] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE:"):
            match = re.fullmatch(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
            require(match is not None and not result, "Estado de instrumentação inválido")
            code = int(match[1])
            require(code in (0, 1), "Instrumentação incompleta ou reprovada")
            if code == 1 or "class" in bundle or "test" in bundle:
                require(bundle.get("class") == expected_class and bundle.get("test") == expected_method,
                        "Identidade de método divergente")
            require(all(bundle.get(k, "1") == "1" for k in ("numtests", "current")),
                    "Quantidade de testes divergente")
            statuses.append(code)
            bundle.clear()
        elif line.startswith("INSTRUMENTATION_CODE:"):
            require(line == "INSTRUMENTATION_CODE: -1" and not result and not bundle and statuses == [1, 0],
                    "Finalização de instrumentação divergente")
            result.append(-1)
    require(statuses == [1, 0] and result == [-1] and not bundle,
            "Instrumentação incompleta ou duplicada")
    require(not any(marker in text for marker in ("FAILURES!!!", "INSTRUMENTATION_FAILED", "INSTRUMENTATION_ABORTED",
                "INSTRUMENTATION_RESULT: shortMsg=", "INSTRUMENTATION_STATUS: stack=")), "Falha de instrumentação")


def parse_proof(raw, tagged, expected_sha, expected_count):
    parse_instrumentation(raw.decode("utf-8", errors="strict"))
    rows = []
    for line in tagged.splitlines():
        if "archive_sha256=" not in line:
            continue
        prefix, _, message = line.partition("archive_sha256=")
        match = METRIC.fullmatch("archive_sha256=" + message)
        require(match is not None and (not prefix or TAG in prefix), "Métrica multimídia inválida")
        rows.append(match.groups())
    require(len(rows) == 1, "Resultado multimídia ausente ou duplicado")
    digest, entries, media, metadata, videos, audios, elapsed = rows[0]
    entries, media, metadata, videos, audios, elapsed = map(int, (entries, media, metadata, videos, audios, elapsed))
    require(digest == expected_sha and media == metadata == expected_count and
            media < entries <= 4096 and 0 < videos <= media and 0 < audios <= media and
            videos + audios <= media and elapsed >= 0, "Prova multimídia divergente")
    return {"archive_sha256": digest, "entries": entries, "routed_media": media, "metadata_inspected": metadata,
            "video_frame_samples": videos, "audio_progress_samples": audios, "import_elapsed_ms": elapsed,
            "instrumentation_sha256": hashlib.sha256(raw).hexdigest(),
            "metrics_sha256": hashlib.sha256(tagged.encode()).hexdigest(), "method": CLASS + "#" + METHOD,
            "api": 35, "scope": "supplemental_unsigned"}


def validate_archive(archive, expected_sha, expected_count):
    archive = Path(archive)
    require(private_execution_allowed(), "Executar somente em ambiente privado autorizado")
    require(isinstance(expected_sha, str) and HEX.fullmatch(expected_sha) and
            type(expected_count) is int and 0 < expected_count < 4096, "Identidade do pacote não adjudicada")
    require(archive.is_file() and not archive.is_symlink() and 0 < archive.stat().st_size <= 640 * 1024 * 1024,
            "Arquivo privado inválido")
    with archive.open("rb") as source:
        require(hashlib.file_digest(source, "sha256").hexdigest() == expected_sha, "ZIP privado divergente")


def stream_archive(serial, archive):
    with Path(archive).open("rb") as source:
        subprocess.run(["adb", "-s", serial, "exec-in", "run-as " + PACKAGE +
                        " sh -c 'mkdir -p files && cat > files/mmbr-opencaster-test.zip'"],
                       stdin=source, check=True, timeout=600)


def run_stage(serial, archive, expected_sha, expected_count, results):
    require(private_execution_allowed() and re.fullmatch(r"emulator-\d+", serial),
            "Emulador privado dedicado obrigatório")
    results = Path(results)
    require(results.is_dir() and not results.is_symlink(), "Pasta de evidências inválida")
    outputs = [results / "opencaster-instrumentation.txt", results / "opencaster-metrics.txt"]
    require(not any(p.exists() or p.is_symlink() for p in outputs), "Não sobrescrever evidências")
    prefix = ["adb", "-s", serial]
    require(subprocess.check_output(prefix + ["shell", "getprop", "ro.kernel.qemu"], text=True).strip() == "1" and
            subprocess.check_output(prefix + ["shell", "getprop", "ro.build.version.sdk"], text=True).strip() == "35",
            "API Android divergente")
    # The existing producer authenticates the archive once before compilation.
    # Stream directly to run-as; the Android importer independently authenticates every entry.
    stream_archive(serial, archive)
    subprocess.run(prefix + ["logcat", "-c"], check=True)
    raw = subprocess.check_output(prefix + ["shell", "am", "instrument", "-w", "-r",
        "-e", "mmbrOpenCasterMedia", "true", "-e", "mmbrOpenCasterArchiveSha", expected_sha,
        "-e", "mmbrOpenCasterExpectedMedia", str(expected_count), "-e", "class", CLASS,
        TEST + "/androidx.test.runner.AndroidJUnitRunner"], timeout=1800)
    tagged = subprocess.check_output(prefix + ["logcat", "-d", "-s", TAG + ":I", "*:S"], text=True, timeout=60)
    for path, data in zip(outputs, (raw, tagged.encode())):
        with path.open("xb") as out:
            out.write(data)
    return parse_proof(raw, tagged, expected_sha, expected_count)
