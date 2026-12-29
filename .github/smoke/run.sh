#!/usr/bin/env bash
# Opens the stored APK as a new user would, then on demo data, and keeps the crash log.
P=app.circlet.dev
O=docs/pr-21/smoke
mkdir -p $O
adb root; adb wait-for-device; sleep 2
adb shell settings put global hide_error_dialogs 1
adb logcat -c
adb install docs/pr-21/apk/app-dev.apk | tee $O/log.txt
adb shell dumpsys package $P | grep -E "versionName|versionCode" | tee -a $O/log.txt
shot() { adb exec-out screencap -p > $O/$1.png; echo "$1 pid=$(adb shell pidof $P)" | tee -a $O/log.txt; }
adb shell am start -W -n $P/app.circlet.MainActivity | tee -a $O/log.txt
sleep 8; shot 1-first-open
adb shell am force-stop $P
D=/data/data/$P/shared_prefs
printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n    <boolean name="prefer_fake" value="true" />\n</map>\n' > /tmp/circlet_debug.xml
U=$(adb shell stat -c %U /data/data/$P | tr -d '\r')
adb shell mkdir -p $D
adb push /tmp/circlet_debug.xml $D/circlet_debug.xml
adb shell chown -R $U:$U $D
adb shell restorecon -R $D
adb shell am start -W -n $P/app.circlet.MainActivity | tee -a $O/log.txt
sleep 10; shot 2-demo
adb shell input swipe 540 1700 540 700 400; sleep 2; shot 3-demo-scrolled
adb shell input tap 540 2200; sleep 4; shot 4-trends
adb logcat -d -v time > /tmp/all.txt
grep -E "FATAL|AndroidRuntime|ANR in" /tmp/all.txt | head -80 > $O/crashes.txt
exit 0
