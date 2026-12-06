#!/bin/bash
# Installs the debug APK, taps through the app, saves screenshots and logcat to ./shots
mkdir -p shots
shot() { adb exec-out screencap -p > "shots/$1.png"; }
tap_text() { # tap the first node whose text contains $1
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml shots/u.xml >/dev/null 2>&1
  python3 - "$1" <<'PY' > /tmp/xy
import sys,re,xml.etree.ElementTree as E
t=sys.argv[1].lower()
for n in E.parse('shots/u.xml').iter('node'):
    if t in (n.get('text') or '').lower() or t in (n.get('content-desc') or '').lower():
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
  if [ -s /tmp/xy ]; then adb shell input tap $(cat /tmp/xy); echo "tapped $1"; sleep 2; else echo "NOT FOUND: $1"; fi
}
adb logcat -c
adb install -r apk/*.apk || exit 1
adb shell pm list packages | grep -i "health" > shots/hc-packages.txt
adb shell dumpsys package com.google.android.apps.healthdata 2>/dev/null | grep -i versionName > shots/hc-version.txt
adb shell am start -n app.helio.aeon/app.helio.ui.MainActivity; sleep 6; shot 01-launch
for t in Sleep Age Health You; do tap_text "$t"; shot "02-tab-$t"; done
adb shell dumpsys package app.helio.aeon | grep -A3 "granted=" | head -20 > shots/perms.txt
tap_text "Grant access"; sleep 3; shot 03-after-grant
adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" > shots/focus-after-grant.txt
adb logcat -d > shots/logcat.txt
cat shots/focus-after-grant.txt
true
