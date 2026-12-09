#!/usr/bin/env bash
set -euo pipefail
umask 077
# Isolated x86_64 feasibility build; no unverified binary or platform-private API.
[[ $# == 1 ]] || exit 2
out="$(realpath -m "$1")"
[[ ! -e "$out" ]] || { echo "Output already exists" >&2; exit 2; }
root="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_NDK_ROOT:?Pinned Android NDK root required}"
test -f "$ANDROID_NDK_ROOT/source.properties"
grep -Eq '^Pkg.Revision *= *28\.2\.13676358 *$' "$ANDROID_NDK_ROOT/source.properties"
toolchain="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64"
export ANDROID_NDK_HOME="$ANDROID_NDK_ROOT"
export PATH="$toolchain/bin:$PATH"
tmp="$(mktemp -d)"
trap 'rm -rf -- "$tmp"' EXIT
cd "$tmp"
curl --fail --location --proto '=https' --tlsv1.2 --retry 2 --max-time 180 \
  https://github.com/openssl/openssl/releases/download/openssl-3.5.10/openssl-3.5.10.tar.gz -o openssl.tar.gz
echo '809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03  openssl.tar.gz' | sha256sum -c -
tar -xzf openssl.tar.gz
cd openssl-3.5.10
./Configure android-x86_64 -D__ANDROID_API__=31 -fPIC no-shared no-tests no-apps no-docs no-legacy no-module no-autoload-config
# Raw archive targets bypass the upstream generated-header/depend wrapper.
# Use the supported build_libs target, which runs build_generated and depend
# before compiling. Check the required generated headers explicitly first.
make -j2 build_generated
test -s include/openssl/opensslv.h
test -s include/openssl/configuration.h
make -j2 build_libs
test -s libcrypto.a
mkdir -p "$out/jni/x86_64" "$out/notices/META-INF"
"$toolchain/bin/x86_64-linux-android31-clang" -Wall -Wextra -Werror -O2 -fPIC -fvisibility=hidden -shared \
  -Wl,--exclude-libs,ALL -Wl,--no-undefined -Wl,-z,relro,-z,now -Wl,-z,max-page-size=16384 \
  -Iinclude "$root/integrations/pin-kdf/pin_kdf.c" libcrypto.a -ldl -pthread \
  -o "$out/jni/x86_64/libmmb_pin_kdf.so"
"$toolchain/bin/llvm-readelf" -d "$out/jni/x86_64/libmmb_pin_kdf.so" > "$out/elf-dynamic.txt"
if grep -E 'NEEDED.*lib(crypto|ssl)\.so' "$out/elf-dynamic.txt"; then
  echo "Private system crypto dependency refused" >&2; exit 1
fi
"$toolchain/bin/llvm-nm" -D --defined-only "$out/jni/x86_64/libmmb_pin_kdf.so" | grep 'Java_br_com_mundomagia_app_NativePinKdf_deriveNative$'
cp LICENSE.txt "$out/notices/META-INF/MMBR-OPENSSL-LICENSE.txt"
cd "$out"
sha256sum jni/x86_64/libmmb_pin_kdf.so > SHA256SUMS
printf 'openssl=3.5.10\nsource_sha256=809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03\nndk=28.2.13676358\nabi=x86_64\nmin_api=31\ncheckout=%s\n' "$(git -C "$root" rev-parse HEAD)" > provenance.txt
