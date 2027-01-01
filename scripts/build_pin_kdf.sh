#!/usr/bin/env bash
set -euo pipefail
umask 077
[[ $# == 1 ]] || exit 2
out="$(realpath -m "$1")"
[[ ! -e "$out" ]] || { echo "Output already exists" >&2; exit 2; }
root="$(cd "$(dirname "$0")/.." && pwd)"
ndk_version=28.2.13676358
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
ndk="${ANDROID_NDK_ROOT:-$sdk/ndk/$ndk_version}"
test -f "$ndk/source.properties"
grep -Eq '^Pkg.Revision *= *28\.2\.13676358 *$' "$ndk/source.properties"
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64"
export ANDROID_NDK_HOME="$ndk" ANDROID_NDK_ROOT="$ndk"
export PATH="$toolchain/bin:$PATH"
tmp="$(mktemp -d)"
trap 'rm -rf -- "$tmp"' EXIT
cd "$tmp"
curl --fail --location --proto '=https' --proto-redir '=https' --tlsv1.2 --retry 2 --max-time 180 \
  https://github.com/openssl/openssl/releases/download/openssl-3.5.10/openssl-3.5.10.tar.gz -o openssl.tar.gz
echo '809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03  openssl.tar.gz' | sha256sum -c -
mkdir -p "$out/notices/META-INF"
for spec in 'x86_64 android-x86_64 x86_64-linux-android31' 'arm64-v8a android-arm64 aarch64-linux-android31' 'armeabi-v7a android-arm armv7a-linux-androideabi31' 'x86 android-x86 i686-linux-android31'; do
  read -r abi config triple <<< "$spec"
  mkdir "$tmp/$abi"
  tar -xzf "$tmp/openssl.tar.gz" -C "$tmp/$abi"
  cd "$tmp/$abi/openssl-3.5.10"
  # 32-bit x86 aligns 8-byte counters to 4 bytes: a speed remark about OpenSSL's own code, with the same result.
  quiet=(); [[ "$abi" != x86 ]] || quiet=(-Wno-atomic-alignment)
  ./Configure "$config" -D__ANDROID_API__=31 "${quiet[@]}" -fPIC no-shared no-tests no-apps no-docs no-legacy no-module no-autoload-config
  # Configure needs the level to choose the compiler, and that compiler already defines it: twice is a warning.
  sed -i 's/-D__ANDROID_API__=31//g' Makefile
  grep -q "$triple-clang" Makefile
  [[ "$("$toolchain/bin/$triple-clang" -dM -E -x c /dev/null | grep '__ANDROID_MIN_SDK_VERSION__ ')" == *" 31" ]]
  make -j2 build_generated
  test -s include/openssl/opensslv.h
  test -s include/openssl/configuration.h
  make -j2 build_libs
  test -s libcrypto.a
  mkdir -p "$out/jni/$abi"
  lib="$out/jni/$abi/libmmb_pin_kdf.so"
  "$toolchain/bin/$triple-clang" -Wall -Wextra -Werror -O2 -fPIC -fvisibility=hidden -shared \
    -Wl,--exclude-libs,ALL -Wl,--no-undefined -Wl,-z,relro,-z,now -Wl,-z,max-page-size=16384 \
    -Iinclude "$root/integrations/pin-kdf/pin_kdf.c" libcrypto.a -ldl -pthread -o "$lib"
  "$toolchain/bin/llvm-strip" --strip-unneeded "$lib"
  "$toolchain/bin/llvm-readelf" -d -l "$lib" > "$out/elf-$abi.txt"
  if grep -E 'NEEDED.*lib(crypto|ssl)\.so' "$out/elf-$abi.txt"; then
    echo "Private system crypto dependency refused" >&2; exit 1
  fi
  "$toolchain/bin/llvm-nm" -D --defined-only "$lib" | grep 'Java_br_com_mundomagia_app_NativePinKdf_deriveNative$'
  cp LICENSE.txt "$out/notices/META-INF/MMBR-OPENSSL-LICENSE.txt"
done
cd "$out"
find jni notices -type f -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS
sha256sum elf-*.txt >> SHA256SUMS
python3 "$root/scripts/verify_pin_kdf.py" "$out" --record
python3 "$root/scripts/verify_pin_kdf.py" "$out"
