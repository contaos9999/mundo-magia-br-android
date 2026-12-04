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
# SDK-recognized development CD signer from the pinned source checkout.
# These publicly documented TEST credentials remain in the private lab directory,
# never in an application/test APK, repository commit or uploaded artifact.
cd_dir=credentials/test/certification-declaration
test "$(git hash-object "$cd_dir/Chip-Test-CD-Signing-Cert.pem")" = 0392cd2b6a5dd6a98b9d06e35fe5a9f07ea761fb
test "$(git hash-object "$cd_dir/Chip-Test-CD-Signing-Key.pem")" = fcf844d3ee0920a872ebea319c276f33e6b5fd5d
install -d -m 700 "$out/lab-cd-signing"
install -m 600 "$cd_dir/Chip-Test-CD-Signing-Cert.pem" "$out/lab-cd-signing/cert.pem"
install -m 600 "$cd_dir/Chip-Test-CD-Signing-Key.pem" "$out/lab-cd-signing/key.pem"
sha256sum "$out/chip-lighting-app" "$out/chip-cert" > "$out/lab-binaries.sha256"
