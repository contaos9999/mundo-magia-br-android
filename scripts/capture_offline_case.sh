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
uidChain="MMBUID${BASHPID}"
uidTools=()
# Root only on a disposable emulator. These non-terminating rules count
# packets; no ACCEPT, DROP, REJECT, policy changes, or system rule flushing.
uid_cleanup() {
  for tool in "${uidTools[@]}"; do
    adb -s "$serial" shell "$tool -w 5 -t filter -D OUTPUT -j $uidChain" >/dev/null 2>&1 || true
    adb -s "$serial" shell "$tool -w 5 -t filter -F $uidChain" >/dev/null 2>&1 || true
    adb -s "$serial" shell "$tool -w 5 -t filter -X $uidChain" >/dev/null 2>&1 || true
  done
}
uid_snapshot() {
  for tool in "${uidTools[@]}"; do
    adb -s "$serial" shell "$tool -w 5 -t filter -L $uidChain -nvx" > "$out/$1-$tool.txt"
  done
}
uid_reset() {
  for tool in "${uidTools[@]}"; do
    adb -s "$serial" shell "$tool -w 5 -t filter -Z $uidChain"
  done
}
printf 'backend=device-any\ncommand=%s\n' "$capture" > "$out/coverage.txt"
cleanup() {
  uid_cleanup
  if [[ "$remote_pid" =~ ^[0-9]+$ ]]; then adb -s "$serial" shell kill -INT "$remote_pid" >/dev/null 2>&1 || true; fi
  if [[ -n "$remote" ]]; then adb -s "$serial" shell rm -f "$remote" "$remote.log" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT
# Enumerate recognition services as candidates, not proof of which component
# the system actually bound. Preserve the system recognition manager dump.
adb -s "$serial" shell cmd package list packages -U | tr -d '\r' > "$out/package-uids.txt"
adb -s "$serial" shell cmd package query-services --brief -a android.speech.RecognitionService > "$out/recognition-services.txt" 2>&1 || true
adb -s "$serial" shell settings get secure voice_recognition_service > "$out/configured-recognizer.txt"
adb -s "$serial" shell dumpsys speech_recognition > "$out/recognition-manager-before.txt" 2>&1 || true
appUid="$(awk '$1=="package:br.com.mundomagia.app" && $2~/^uid:[0-9]+$/{sub(/^uid:/,"",$2);print $2}' "$out/package-uids.txt" | tr -d '\r')"
[[ "$appUid" =~ ^[0-9]+$ ]]
{
  printf 'br.com.mundomagia.app\nbr.com.mundomagia.app.test\n'
  sed -nE 's/^[[:space:]]*([A-Za-z0-9_.]+)\/[^[:space:]]+.*/\1/p' "$out/recognition-services.txt" "$out/configured-recognizer.txt"
} | sort -u > "$out/uid-packages.txt"
python3 - "$out" <<'UIDMAP'
import pathlib,re,sys
p=pathlib.Path(sys.argv[1])
packages=set((p/'uid-packages.txt').read_text().splitlines())
rows={}
for line in (p/'package-uids.txt').read_text().splitlines():
    m=re.fullmatch(r'package:([\w.]+)\s+uid:(\d+)',line.strip())
    if m and m[1] in packages: rows[m[1]]=int(m[2])
assert 'br.com.mundomagia.app' in rows and 'br.com.mundomagia.app.test' in rows
(p/'uid-map.tsv').write_text(''.join(f'{pkg}\t{uid}\n' for pkg,uid in sorted(rows.items())))
UIDMAP
mapfile -t uids < <(cut -f2 "$out/uid-map.tsv" | sort -nu)
[[ "${#uids[@]}" -ge 1 ]]
for tool in iptables ip6tables; do
  adb -s "$serial" shell "$tool -w 5 -t filter -N $uidChain"
  uidTools+=("$tool")
  for uid in "${uids[@]}"; do
    [[ "$uid" =~ ^[0-9]+$ ]]
    adb -s "$serial" shell "$tool -w 5 -t filter -A $uidChain -m owner --uid-owner $uid"
  done
  adb -s "$serial" shell "$tool -w 5 -t filter -I OUTPUT 1 -j $uidChain"
done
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
uid_reset
start control
adb -s "$serial" shell am instrument -w -e mmbCapture true -e class "br.com.mundomagia.app.Phase02PrivacyMaterialTest#uidAttributionPositiveControl" "$runner" > "$out/uid-control-instrumentation.txt"
grep -Eq '^OK \(1 test\)' "$out/uid-control-instrumentation.txt"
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
uid_snapshot control
for tool in "${uidTools[@]}"; do
  awk -v uid="$appUid" '$1~/^[0-9]+$/ && $NF==uid && $1>0{ok=1} END{exit !ok}' "$out/control-$tool.txt"
done
# Leave the network enabled; disabling it would not prove absence of attempts.
uid_reset
start offline
instrumentation_status=(0 0)
adb -s "$serial" shell am instrument -w -e mmbCapture true -e class "$test" "$runner" | tee "$out/instrumentation.txt" || instrumentation_status=("${PIPESTATUS[@]}")
# Include a bounded post-operation window; do not stop on a merely queued callback.
sleep 3
stop offline
uid_snapshot offline
adb -s "$serial" shell dumpsys speech_recognition > "$out/recognition-manager-after.txt" 2>&1 || true
sha256sum "$out/control.pcap" "$out/offline.pcap" > "$out/sha256.txt"
count="$(wc -l < "$out/offline-ip.txt")"
printf 'test=%s\nobserved_device_ip_packets=%s\ninstrumentation_adb_exit=%s\ninstrumentation_tee_exit=%s\n' \
  "$test" "$count" "${instrumentation_status[@]}" > "$out/result.txt"
for stats in "$out/control-capture-stats.txt" "$out/offline-capture-stats.txt"; do
  grep -Eq '^0 packets? dropped by kernel' "$stats" || { echo "UNADJUDICATED: packet drop statistics unavailable or nonzero" >> "$out/result.txt"; exit 1; }
done
# Verify the instrumentation only after collecting its network evidence.
if (( instrumentation_status[0] != 0 || instrumentation_status[1] != 0 )) ||
   ! grep -Eq '^OK \(1 test\)[[:space:]]*$' "$out/instrumentation.txt" ||
   grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED' "$out/instrumentation.txt"; then
  echo "UNADJUDICATED: exact instrumentation test did not succeed" >> "$out/result.txt"
  exit 1
fi
# Every selected UID must have one readable, zero-packet rule in both families.
# No inference about delegated DNS/system services or the provider's private files.
for tool in "${uidTools[@]}"; do
  for uid in "${uids[@]}"; do
    if ! awk -v uid="$uid" '$1~/^[0-9]+$/ && $NF==uid {n++;if($1!=0)bad=1} END{exit !(n==1&&!bad)}' "$out/offline-$tool.txt"; then
      printf 'UNADJUDICATED: observed traffic or missing counter for %s UID %s\n' "$tool" "$uid" | tee -a "$out/result.txt"
      exit 1
    fi
  done
done
echo 'ZERO DIRECT OUTPUT PACKETS FOR ENUMERATED UID RULES; DEVICE TRAFFIC AND DELEGATED SERVICES REQUIRE REVIEW.' | tee -a "$out/result.txt"
if [[ "$count" != 0 ]]; then
  echo 'UNADJUDICATED: device traffic remains; correlate system and delegated services.' | tee -a "$out/result.txt"
  exit 1
fi
echo 'ZERO OBSERVED DEVICE IP PACKETS IN THIS CAPTURE WINDOW ONLY.' | tee -a "$out/result.txt"
