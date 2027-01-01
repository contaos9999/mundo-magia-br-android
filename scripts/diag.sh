#!/usr/bin/env bash
q="$RUNNER_TEMP/queda"; mkdir -p "$q"
adb logcat -G 4M || true
(adb logcat -v threadtime > "$q/logcat.txt" 2>&1) &
(while sleep 5; do printf '%s ' "$(date -u +%T)"; for p in $(pgrep qemu-system); do ps -p $p -o rss=,nlwp=,pcpu= | tr '\n' ' '; ls /proc/$p/fd 2>/dev/null | wc -l | tr '\n' ' '; done; echo; done > "$q/emulador.txt") & w=$!
rc=0; bash scripts/run_android_instrumented.sh || rc=$?
kill $w || true
tail -c 6000000 "$q/logcat.txt" > "$q/fim-logcat.txt"; rm "$q/logcat.txt"
sudo dmesg > "$q/dmesg.txt" || true
for d in /tmp/android-* "$HOME/.android"; do find "$d" -name '*.dmp' 2>/dev/null; done | sort -u | tee "$q/dumps.txt" | while read -r f; do cp "$f" "$q/"; done
ls -laR /tmp/android-runner > "$q/pasta.txt" 2>&1 || true
exit $rc
