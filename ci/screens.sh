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
open; shot 1-disclaimer 8
prefs "$H<boolean name=\"disclaimer_accepted\" value=\"true\" /></map>"
open; shot 2-permissions 6
adb shell input swipe 500 1500 500 500 300; shot 2b-permissions 2
adb shell dumpsys deviceidle whitelist +$P
DONE="<boolean name=\"disclaimer_accepted\" value=\"true\" /><boolean name=\"adb_paired\" value=\"true\" />"
prefs "$H$DONE</map>"
open; shot 3-wizard 8
CHK=$(($(date +%s)*1000))
prefs "$H$DONE<boolean name=\"wizard_completed\" value=\"true\" /><string name=\"last_call_check\">$CHK;42;true;true;-38.2;-20.1;17.6</string></map>"
open; sleep 12; shot 4-home 3
adb shell input swipe 500 1500 500 500 300; shot 4b-home 2
prefs "$H$DONE<boolean name=\"wizard_completed\" value=\"true\" /><string name=\"last_call_check\">$CHK;42;true;false;-38.2;;17.6</string></map>"
open; sleep 12; shot 5-home-oneside 3
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml shots/home.xml >/dev/null
B=$(python3 - <<'PY'
import re
s=open('shots/home.xml').read()
for d in ('開啟設定','打開設定','設定','ettings'):
    m=re.search(r'content-desc="[^"]*%s[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%d,s)
    if m: a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
echo "settings at $B"; [ -n "$B" ] && adb shell input tap $B; shot 6-settings 4
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml shots/set.xml >/dev/null
C=$(python3 -c "
import re;s=open('shots/set.xml').read()
m=re.search(r'text=\"[^\"]*聲音[^\"]*\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else None")
echo "sound group at $C"; [ -n "$C" ] && [ "$C" != None ] && adb shell input tap $C; shot 7-settings-group 3
adb logcat -d -b crash > shots/crash.txt; adb logcat -d | grep -E "CV:|AndroidRuntime" | tail -150 > shots/log.txt
! grep -q "$P" shots/crash.txt
