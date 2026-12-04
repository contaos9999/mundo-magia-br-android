#!/usr/bin/env bash
# Separate x86_64 emulator-only derivative, not a production SDK artifact.
set -eo pipefail
umask 077
test "$#" = 2
workspace="$(cd "$(dirname "$0")/.." && pwd)"
out="$(realpath -m "$1")"
deps="$(realpath "$2")"
test ! -e "$out"
src="$(mktemp -d)"
trap 'rm -rf "$src"' EXIT
git clone --depth 1 --branch v1.6.1.0 https://github.com/project-chip/connectedhomeip.git "$src/chip"
cd "$src/chip"
rev=3bcdd56ba54fb88b2afb4bfef575014671df7aa7
test "$(git rev-parse HEAD)" = "$rev"
python3 scripts/checkout_submodules.py --shallow --platform android
python3 "$workspace/scripts/prepare_matter_android_java_deps.py" "$PWD" "$workspace/scripts/matter-android-java-deps.sha256" --verified-dir "$deps"
patch="$workspace/integrations/matter/android/commissioning-ipk.patch"
git apply --check "$patch"
git apply "$patch"
# Keep built-in keys disabled. Only an explicitly registered development CD
# signer can be used in this lab. All signature, chain and revocation checks remain.
python3 - <<'PY'
from pathlib import Path
p=Path("src/controller/java/AndroidDeviceControllerWrapper.cpp")
s=p.read_text()
old="verifier->EnableCdTestKeySupport(false);"
assert s.count(old)==1
assert s.count("cdTrustStore->SetAllowBuiltInKeys(false);")==1
p.write_text(s.replace(old,"verifier->EnableCdTestKeySupport(true);"))
PY
git diff --check
source scripts/bootstrap.sh
target=android-x64-chip-tool
./scripts/build/build_examples.py --target "$target" gen
ninja -C "out/$target"
# Same GN output layout as the pinned production build. The successful
# link step writes lib/jni/x86_64, not lib/src/jni/x86_64.
native_dir="out/$target/lib/jni/x86_64"
for so in libCHIPController.so libc++_shared.so; do
  test -s "$native_dir/$so" && test -f "$native_dir/$so" && test ! -L "$native_dir/$so" || {
    echo "Missing expected native SDK output: $native_dir/$so" >&2
    exit 1
  }
done
mkdir -p "$out/jni/x86_64"
for so in libCHIPController.so libc++_shared.so; do
  cp "$native_dir/$so" "$out/jni/x86_64/"
done
cp LICENSE "$out/LICENSE"
printf '%s\n' "$rev" > "$out/revision.txt"
printf '%s\n' 'virtual-matter-emulator-only-v1' > "$out/purpose.txt"
sha256sum "$patch" | cut -d' ' -f1 > "$out/base-patch.sha256"
sha256sum "$workspace/scripts/build_matter_virtual_android_sdk.sh" | cut -d' ' -f1 > "$out/builder.sha256"
(cd "$out"; find jni -type f -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS)
