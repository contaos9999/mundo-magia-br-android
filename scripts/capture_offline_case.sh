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
# No legacy console fallback: the previous three 24-byte PCAPs showed
# that it cannot even observe the positive control on this emulator.
commandFile="${5:?verified device capture command file}"
capture="$(cat "$commandFile")"
[[ "$capture" == tcpdump || "$capture" == "/data/local/tmp/mmb-capture-tool/ld-linux-x86-64.so.2 --library-path /data/local/tmp/mmb-capture-tool /data/local/tmp/mmb-capture-tool/tcpdump" ]]
[[ "$(adb -s "$serial" shell id -u | tr -d '\r')" == 0 ]]
nonce="mmb-offline-$(date +%s)-$$"
remote=""
remote_pid=""
printf 'backend=device-any\ncommand=%s\n' "$capture" > "$out/coverage.txt"
cleanup() {
  if [[ "$remote_pid" =~ ^[0-9]+$ ]]; then adb -s "$serial" shell kill -INT "$remote_pid" >/dev/null 2>&1 || true; fi
  if [[ -n "$remote" ]]; then adb -s "$serial" shell rm -f "$remote" "$remote.log" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT
start() {
  remote="/data/local/tmp/$nonce-$1.pcap"
  remote_pid="$(adb -s "$serial" shell "exec 3>&1; ($capture --immediate-mode -i any -p -s 0 -U -w $remote > $remote.log 2>&1 </dev/null 3>&- & echo \$! >&3)" | tr -d '\r')"
  [[ "$remote_pid" =~ ^[0-9]+$ ]]
  for i in $(seq 1 20); do
    adb -s "$serial" shell kill -0 "$remote_pid"
    if adb -s "$serial" shell "grep -q 'listening on any' $remote.log"; then return; fi
    sleep 0.25
  done
  echo "UNADJUDICATED: device capture failed to start" >&2
  return 1
}
stop() {
  adb -s "$serial" shell kill -INT "$remote_pid"
  for i in $(seq 1 20); do
    if adb -s "$serial" shell "grep -q 'packets dropped by kernel' $remote.log"; then break; fi
    sleep 0.25
  done
  adb -s "$serial" pull "$remote" "$out/$1.pcap"
  adb -s "$serial" pull "$remote.log" "$out/$1-capture-stats.txt"
  adb -s "$serial" shell rm -f "$remote" "$remote.log"
  remote_pid="";remote=""
  tcpdump -nn -r "$out/$1.pcap" 'ip or ip6' > "$out/$1-ip.txt" 2> "$out/$1-decode.txt"
}
# Positive control: separate window, no contact with external internet.
# A capture that cannot observe known IP traffic is not usable evidence.
start control
adb -s "$serial" shell ping -c 2 -W 2 10.0.2.2 > "$out/control-ping.txt" 2>&1 || true
# Do not signal the capture while packets are still buffered in the capture ring.
# -U only flushes the output file; --immediate-mode configures packet delivery.
for i in $(seq 1 40); do
  bytes="$(adb -s "$serial" shell stat -c %s "$remote" | tr -d '\r')"
  if [[ "$bytes" =~ ^[0-9]+$ ]] && (( bytes > 24 )); then break; fi
  sleep 0.25
done
printf 'control_bytes_before_interrupt=%s\n' "$bytes" >> "$out/coverage.txt"
stop control
grep -E '10\.0\.2\.2: ICMP echo request' "$out/control-ip.txt" >/dev/null
grep -Eq '^0 packets? dropped by kernel' "$out/control-capture-stats.txt"
# Leave the network enabled; disabling it would not prove absence of attempts.
start offline
adb -s "$serial" shell am instrument -w -e mmbCapture true -e class "$test" "$runner" | tee "$out/instrumentation.txt"
# Include a bounded post-operation window; do not stop on a merely queued callback.
sleep 3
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
for stats in "$out/control-capture-stats.txt" "$out/offline-capture-stats.txt"; do
  grep -Eq '^0 packets? dropped by kernel' "$stats" || { echo "UNADJUDICATED: packet drop statistics unavailable or nonzero" >> "$out/result.txt"; exit 1; }
done
