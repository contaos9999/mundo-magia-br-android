#!/usr/bin/env bash
# Build the two missing Linux lab tools once from the pinned upstream.
set -euo pipefail
test "$#" = 1
out="$(realpath -m "$1")"
test ! -e "$out"
src="$(mktemp -d)"
trap 'rm -rf "$src"' EXIT
git clone --depth 1 --branch v1.6.1.0 https://github.com/project-chip/connectedhomeip.git "$src/chip"
cd "$src/chip"
test "$(git rev-parse HEAD)" = 3bcdd56ba54fb88b2afb4bfef575014671df7aa7
python3 scripts/checkout_submodules.py --shallow --platform linux
# Add the existing upstream chip-cert target to the lighting example default
# group, sharing its pinned GN graph. No source changes to either executable.
python3 - <<'PY'
from pathlib import Path
p=Path('examples/lighting-app/linux/BUILD.gn')
s=p.read_text()
old='group("default") {\n  deps = [ ":linux" ]\n}'
new='group("default") {\n  deps = [ ":linux", "${chip_root}/src/tools/chip-cert" ]\n}'
assert s.count(old)==1
p.write_text(s.replace(old,new))
PY
scripts/examples/gn_build_example.sh examples/lighting-app/linux "$out"
test -x "$out/chip-lighting-app" && test -x "$out/chip-cert"
sha256sum "$out/chip-lighting-app" "$out/chip-cert" > "$out/lab-binaries.sha256"
