#!/usr/bin/env bash
# CI-only, x86_64 disposable emulator. Reuse the runner's packaged tcpdump,
# not an unverified downloaded Android executable. No changes to SELinux.
set -euo pipefail
serial="${1:?emulator serial}"
out="${2:?receipt directory}"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
mkdir -p "$out"
adb -s "$serial" root
adb -s "$serial" wait-for-device
[[ "$(adb -s "$serial" shell id -u | tr -d '\r')" == 0 ]]
[[ "$(adb -s "$serial" shell getprop ro.product.cpu.abi | tr -d '\r')" == x86_64 ]]
if adb -s "$serial" shell 'command -v tcpdump >/dev/null && tcpdump -D' > "$out/interfaces.txt" 2>&1; then
  printf 'tcpdump\n' > "$out/command.txt"
  exit 0
fi
# Linux kernel on this x86_64 emulator can run the host ELF with its matching
# glibc loader if the image permits it. Verify that capability, otherwise fail.
dir=/data/local/tmp/mmb-capture-tool
adb -s "$serial" shell "mkdir -p $dir && chmod 700 $dir"
bin="$(readlink -f "$(command -v tcpdump)")"
ldd "$bin" > "$out/ldd.txt"
! grep -q 'not found' "$out/ldd.txt"
mapfile -t libs < <(awk '{for(i=1;i<=NF;i++)if($i~/^\//){print $i;break}}' "$out/ldd.txt" | sort -u)
loader=""
: > "$out/tool-sha256.txt"
sha256sum "$bin" >> "$out/tool-sha256.txt"
adb -s "$serial" push "$bin" "$dir/tcpdump"
for lib in "${libs[@]}"; do
  name="$(basename "$lib")"
  [[ "$name" =~ ^[A-Za-z0-9._+-]+$ ]]
  sha256sum "$lib" >> "$out/tool-sha256.txt"
  adb -s "$serial" push "$lib" "$dir/$name"
  case "$name" in ld-linux-x86-64.so.2) loader="$dir/$name";; esac
done
[[ -n "$loader" ]]
adb -s "$serial" shell "chmod 700 $dir/tcpdump $loader"
cmd="$loader --library-path $dir $dir/tcpdump"
adb -s "$serial" shell "$cmd -D" > "$out/interfaces.txt" 2>&1
grep -Eq '(^|[[:space:]])any([[:space:]]|$)' "$out/interfaces.txt"
printf '%s\n' "$cmd" > "$out/command.txt"
