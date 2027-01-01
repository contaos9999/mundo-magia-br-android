#!/usr/bin/env bash
P=br.com.mundomagia.app
adb install -r -t app/build/outputs/apk/debug/app-debug.apk >/dev/null && adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null || exit 9
pid=$(pgrep -o qemu-system); ok=0
for n in $(seq 1 25); do
  timeout 25 adb shell am instrument -w -e class $P.MagicHomeHeaderTest $P.test/androidx.test.runner.AndroidJUnitRunner > r.txt 2>&1; rc=$?
  if grep -q '^OK' r.txt; then ok=$((ok+1)); continue; fi
  echo "RESULTADO volta $n rc=$rc certas=$ok"; head -c 1500 r.txt
  if [ $rc = 124 ] || ! timeout 5 adb shell true; then
    echo "RESULTADO CONGELOU na volta $n"
    sudo timeout 60 gdb -p "$pid" -batch -ex 'thread apply all bt 24' 2>&1 | grep -E '^(Thread|#)' | cut -c1-200 | sed 's/^/PILHA /'
    exit 1
  fi
  exit 2
done
echo "RESULTADO 25 voltas, certas=$ok"
