#!/usr/bin/env bash
q="$RUNNER_TEMP/queda"; mkdir -p "$q"
adb logcat -G 4M || true
(adb logcat -v threadtime > "$q/logcat.txt" 2>&1) &
(while sleep 5; do printf '%s ' "$(date -u +%T)"; for p in $(pgrep qemu-system); do ps -p $p -o rss=,nlwp=,pcpu= | tr '\n' ' '; ls /proc/$p/fd 2>/dev/null | wc -l | tr '\n' ' '; done; echo; done > "$q/emulador.txt") & w=$!
if [ "$1" = cabecalho ]; then echo 'android.testInstrumentationRunnerArguments.class=br.com.mundomagia.app.MagicHomeHeaderTest' >> "$HOME/.gradle/gradle.properties"; fi
# The machine stopped talking in the middle of a test: photograph what the emulator is doing, twice.
(while sleep 4; do a=$(stat -c %s "$q/logcat.txt"); sleep 7; b=$(stat -c %s "$q/logcat.txt")
  if [ "$a" = "$b" ] && grep 'TestRunner: ' "$q/logcat.txt" | tail -n 1 | grep -q started; then
    for n in 1 2; do sudo timeout 40 gdb -p "$(pgrep -o qemu-system)" -batch -ex 'thread apply all bt 30' > "$q/pilha$n.txt" 2>&1; done; break; fi; done) &
rc=0; bash scripts/run_android_instrumented.sh || rc=$?
kill $w || true
tail -c 6000000 "$q/logcat.txt" > "$q/fim-logcat.txt"; rm "$q/logcat.txt"
sudo dmesg > "$q/dmesg.txt" || true
for d in /tmp/android-* "$HOME/.android"; do find "$d" -name '*.dmp' 2>/dev/null; done | sort -u | tee "$q/dumps.txt" | while read -r f; do cp "$f" "$q/"; done
ls -laR /tmp/android-runner > "$q/pasta.txt" 2>&1 || true
exit $rc
