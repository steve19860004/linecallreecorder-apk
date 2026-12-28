#!/usr/bin/env bash
# Runs the real recorder as the shell user (as the daemon does) against a simulated call.
P=com.steve.linecallrec
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb shell dumpsys package com.android.shell | grep -E "CAPTURE_VOICE_COMMUNICATION_OUTPUT|MODIFY_AUDIO_ROUTING" | sort -u | sed 's/^/@@PERM /'
APK=$(adb shell pm path $P | head -1 | tr -d '\r' | sed 's/package://')
adb logcat -c
for n in 1 2 3; do adb shell "CLASSPATH=$APK timeout 60 app_process /system/bin $P.server.CallSimulation /data/local/tmp/call$n.ogg" 2>&1 | sed "s/^/@@$n /"; done
adb pull /data/local/tmp/call1.ogg . && (ffprobe -v error -show_entries format=duration:stream=codec_name,channels -of compact call1.ogg; ffmpeg -hide_banner -i call1.ogg -af volumedetect -f null - 2>&1 | grep _volume) | sed 's/^/@@OGG /'
adb logcat -d | grep -E " (E|W) CV:" | tail -15 | sed 's/^/@@LOG /'
