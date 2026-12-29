#!/usr/bin/env bash
# Runs the real recorder as the shell user (as the daemon does) against a simulated call, then checks that the
# recorder brings the app back after a force stop.
P=com.steve.linecallrec; fail=0
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
APK=$(adb shell pm path $P | head -1 | tr -d '\r' | sed 's/package://')
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
adb logcat -c
for mode in normal bypass; do
  out=$(adb shell "CLASSPATH=$APK timeout 60 app_process /system/bin $P.server.CallSimulation /data/local/tmp/$mode.ogg $mode" 2>&1); echo "$out" | sed "s/^/@@$mode /"
  echo "$out" | grep -q "isOtherHeard=true" && echo "@@RESULT sdk=$SDK capture-$mode OK" || { echo "@@RESULT sdk=$SDK capture-$mode FAILED"; [ "$SDK" -ge 34 ] && fail=1; }
done
adb logcat -d | grep -E " [EWI] CV:(Voip|Host)" | tail -30 | sed 's/^/@@LOG /'
# --- guardian
adb shell am force-stop $P
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name=\"disclaimer_accepted\" value=\"true\" /><boolean name=\"adb_paired\" value=\"true\" /><boolean name=\"wizard_completed\" value=\"true\" /></map>" | adb shell "run-as $P sh -c 'mkdir -p shared_prefs; cat > shared_prefs/callvault_prefs.xml'"
adb shell am start -W -n $P/.MainActivity > /dev/null; sleep 6
adb shell "setsid sh -c 'CLASSPATH=$APK exec app_process / $P.server.RecorderServer $APK' >/dev/null 2>&1 </dev/null & sleep 3"
sleep 8; adb shell input keyevent HOME; sleep 2
adb logcat -c
for n in 1 2; do
  before=$(adb shell pidof $P | tr -d '\r'); adb shell am force-stop $P; sleep 1; gone=$(adb shell pidof $P | tr -d '\r'); sleep 14
  after=$(adb shell pidof $P | tr -d '\r')
  fgs=$(adb shell dumpsys activity services $P | grep -c "DaemonKeepAliveService")
  if [ -n "$after" ] && [ "$after" != "$before" ] && [ "$fgs" -gt 0 ]; then r=OK; else r=FAILED; [ "$SDK" -ge 34 ] && fail=1; fi
  echo "@@RESULT sdk=$SDK guardian-$n $r before=$before gone='$gone' after=$after service=$fgs"
done
adb logcat -d | grep -E "CV:(AppGuardian|DaemonKeepAlive|VoipDetect)" | tail -25 | sed 's/^/@@LOG /'
exit $fail
