#!/usr/bin/env bash
# Isolated, synthetic emulator only. Run after installing the APK and test APK.
# Captures device-wide IP traffic; a nonzero count is not adjudicated as app traffic.
# No automatic workflow, no retries, no personal audio or credentials.
set -euo pipefail
umask 077
serial="${1:?emulator serial}"
runner="${2:?instrumentation package/runner}"
test="${3:?exact offline test class#method}"
out="${4:?private output directory}"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
[[ "$test" =~ ^[A-Za-z0-9_.]+#[A-Za-z0-9_]+$ ]]
command -v adb >/dev/null
command -v tcpdump >/dev/null
mkdir -p "$out"
out="$(cd "$out" && pwd)"
avd="$(adb -s "$serial" emu avd name | tr -d '\r' | head -n 1)"
[[ "$avd" =~ ^[A-Za-z0-9_.-]+$ ]]
root="${ANDROID_AVD_HOME:-$HOME/.android/avd}/$avd.avd/console_out"
nonce="mmb-offline-$(date +%s)-$$"
active=""
backend=console
remote=""
remote_pid=""
if adb -s "$serial" shell 'command -v tcpdump' >/dev/null 2>&1; then
  adb -s "$serial" root >/dev/null 2>&1 || true
  adb -s "$serial" wait-for-device
  if [[ "$(adb -s "$serial" shell id -u | tr -d '\r')" == 0 ]]; then backend=device-any; fi
fi
printf 'backend=%s\n' "$backend" > "$out/coverage.txt"
if [[ "$backend" == console ]]; then printf 'LIMITATION: legacy cellular/WAN only on modern emulators; netsim Wi-Fi not covered.\n' >> "$out/coverage.txt"; fi
console() {
  local reply
  reply="$(adb -s "$serial" emu network capture "$1" "$2" | tr -d '\r')"
  printf '%s\n' "$reply"
  [[ "$reply" != *KO* && "$reply" == *OK* ]]
}
cleanup() {
  if [[ "$backend" == device-any ]]; then
    if [[ "$remote_pid" =~ ^[0-9]+$ ]]; then adb -s "$serial" shell kill -INT "$remote_pid" >/dev/null 2>&1 || true; fi
    if [[ -n "$remote" ]]; then adb -s "$serial" shell rm -f "$remote" "$remote.log" >/dev/null 2>&1 || true; fi
  elif [[ -n "$active" ]]; then console stop "$active" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT
start() {
  active="$nonce-$1.pcap"
  if [[ "$backend" == device-any ]]; then
    remote="/data/local/tmp/$active"
    remote_pid="$(adb -s "$serial" shell "tcpdump -i any -p -s 0 -U -w $remote > $remote.log 2>&1 </dev/null & echo \$!" | tr -d '\r')"
    [[ "$remote_pid" =~ ^[0-9]+$ ]]
    sleep 1
    adb -s "$serial" shell kill -0 "$remote_pid"
  else console start "$active"; fi
}
stop() {
  local name="$active"
  if [[ "$backend" == device-any ]]; then
    adb -s "$serial" shell kill -INT "$remote_pid"
    sleep 1
    adb -s "$serial" pull "$remote" "$out/$1.pcap"
    adb -s "$serial" pull "$remote.log" "$out/$1-capture-stats.txt"
    adb -s "$serial" shell rm -f "$remote" "$remote.log"
    remote_pid="";remote=""
  else
    console stop "$name"
    test -s "$root/$name"
    cp "$root/$name" "$out/$1.pcap"
  fi
  active=""
  tcpdump -nn -r "$out/$1.pcap" 'ip or ip6' > "$out/$1-ip.txt" 2> "$out/$1-decode.txt"
}
# Positive control: separate window, no contact with external internet.
# A capture that cannot observe known IP traffic is not usable evidence.
start control
adb -s "$serial" shell ping -c 1 -W 2 10.0.2.2 >/dev/null 2>&1 || true
stop control
grep -E '10\.0\.2\.2: ICMP echo request' "$out/control-ip.txt" >/dev/null
# Leave the network enabled; disabling it would not prove absence of attempts.
start offline
adb -s "$serial" shell am instrument -w -e mmbCapture true -e class "$test" "$runner" | tee "$out/instrumentation.txt"
stop offline
grep -Eq '^OK \([1-9][0-9]* tests?\)' "$out/instrumentation.txt"
if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED' "$out/instrumentation.txt"; then exit 1; fi
sha256sum "$out/control.pcap" "$out/offline.pcap" > "$out/sha256.txt"
count="$(wc -l < "$out/offline-ip.txt")"
printf 'test=%s\nobserved_device_ip_packets=%s\n' "$test" "$count" > "$out/result.txt"
if [[ "$count" != 0 ]]; then
  echo 'UNADJUDICATED: traffic observed; attribute by UID/provider, do not certify.' | tee -a "$out/result.txt"
  exit 1
fi
echo 'ZERO OBSERVED IP PACKETS IN THIS CAPTURE WINDOW ONLY; coverage and provider attribution still required.' | tee -a "$out/result.txt"
if [[ "$backend" != device-any ]]; then exit 1; fi
for stats in "$out/control-capture-stats.txt" "$out/offline-capture-stats.txt"; do
  grep -Eq '^0 packets? dropped by kernel' "$stats" || { echo "UNADJUDICATED: packet drop statistics unavailable or nonzero" >> "$out/result.txt"; exit 1; }
done
