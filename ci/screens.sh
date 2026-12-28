#!/usr/bin/env bash
# Opens the debug build on an emulator and photographs each screen; fails if the app crashed.
set -u
P=com.steve.linecallrec; mkdir -p shots
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb root; sleep 3; adb wait-for-device
adb shell "setprop persist.sys.locale zh-TW; stop; start"; sleep 10
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && adb shell pm path $P >/dev/null 2>&1; do sleep 3; done; sleep 25
adb shell getprop persist.sys.locale
adb logcat -c
clear_dialog() { for _ in 1 2 3 4; do adb shell dumpsys window | grep -q "mCurrentFocus.*systemui" || return 0; adb shell input keyevent BACK; sleep 1; done; }
shot() { sleep "${2:-4}"; clear_dialog; adb exec-out screencap -p > "shots/$1.png"; }
open() { adb shell am start -W -n $P/.MainActivity >/dev/null; }
prefs() { adb shell am force-stop $P; printf '%s' "$1" | adb shell "run-as $P sh -c 'mkdir -p shared_prefs; cat > shared_prefs/$F.xml'"; }
F=$(sed -n 's/.*PREFS_NAME = "\(.*\)".*/\1/p' app/src/main/java/com/steve/linecallrec/data/AppPreferences.kt | head -1); [ -n "$F" ] || F=${P}_preferences
echo "prefs file $F"
H="<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>"
DONE="<boolean name=\"disclaimer_accepted\" value=\"true\" />"
for b in XIAOMI VIVO_CHINA VIVO_OVERSEAS OPPO SAMSUNG OTHER; do
  adb shell setprop debug.linerec.brand $b
  prefs "$H$DONE</map>"; open; shot "$b" 6
done
adb logcat -d -b crash > shots/crash.txt; adb logcat -d | grep -E "CV:|AndroidRuntime" | tail -150 > shots/log.txt
! grep -q "$P" shots/crash.txt
