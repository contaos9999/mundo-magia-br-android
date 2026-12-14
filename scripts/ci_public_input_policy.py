"""Narrow historical reuse and fail-closed public media admission."""
from pathlib import Path

REPO = "contaos9999/mundo-magia-br-android"
CATALOGUE62_MARKER = Path("matrizes/catalogue62-1/criterios_certificacao.csv")
PRIVATE_MEDIA_REQUIRED = (
    "The canonical Catalogue 62 narration requires the authorized private producer. "
    "Do not restore F04, synthesize replacement audio, or publish private APKs/media. "
    "The material gate remains pending until authorized execution is authenticated."
)


def historical_cv_reuse_allowed(pr):
    """Reuse only the original immutable CVs, not a current-destination PASS."""
    head, base = pr.get("head", {}), pr.get("base", {})
    if (head.get("repo", {}).get("full_name") != REPO or
            base.get("repo", {}).get("full_name") != REPO or
            "ci:full" in {x["name"] for x in pr.get("labels", [])}):
        return False
    return ((head.get("ref") in {"feat/mmbr-phase05-essential", "feat/mmbr-phase06-home"}
             and base.get("ref") == "feat/mmbr-phase03-transport") or
            (pr.get("number") == 27 and head.get("ref") == "staging/mmbr-f11-f19a"
             and base.get("ref") == "main"))


def require_public_legacy_narration(root, compiled_entries=None):
    marker = Path(root) / CATALOGUE62_MARKER
    if marker.exists() or marker.is_symlink() or compiled_entries == 275:
        raise ValueError(PRIVATE_MEDIA_REQUIRED)


if __name__ == "__main__":
    try:
        require_public_legacy_narration(Path(__file__).resolve().parents[1])
    except ValueError as exc:
        raise SystemExit(str(exc)) from None
