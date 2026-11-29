#!/usr/bin/env bash
# Runs inside an emulator: starts the shrunk release build and proves that it works. The torrent engine is the part that can break silently
# (it is called from native code by name), so the check opens the page that starts it and requires the app's own "engine started" log line.
set -u
out="${1:-check}"; apk="$2"; mkdir -p "$out"
adb install -r "$apk" >/dev/null || { echo "install failed"; exit 1; }
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "$out/$1.png"; echo "shot $1 $(stat -c %s "$out/$1.png")"; }
adb logcat -c
adb shell am start -n cc.ka4alka.tv/.MainActivity >/dev/null
sleep 14
# A fresh install shows the tip about downloading to a computer; Back closes it.
adb shell input keyevent KEYCODE_BACK
sleep 26
shot home 3
adb shell input keyevent KEYCODE_DPAD_CENTER
sleep 20
shot detail 3
adb shell input keyevent KEYCODE_BACK
sleep 3
adb shell am start -n cc.ka4alka.tv/.MainActivity --es screen downloads >/dev/null
sleep 30
shot downloads 3
adb logcat -d > "$out/logcat.txt"
fail=0
if grep -q "Kachalka.*engine started" "$out/logcat.txt"; then echo "OK: the torrent engine started in the release build"; else echo "FAIL: no 'engine started' line"; grep -n "Kachalka" "$out/logcat.txt" | tail -20; fail=1; fi
if grep -q "FATAL EXCEPTION" "$out/logcat.txt"; then echo "FAIL: the app crashed"; grep -n -A12 "FATAL EXCEPTION" "$out/logcat.txt" | head -40; fail=1; fi
for f in home detail downloads; do [ -s "$out/$f.png" ] || { echo "FAIL: no screenshot $f"; fail=1; }; done
exit $fail
