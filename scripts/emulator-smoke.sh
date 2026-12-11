#!/bin/bash
# Installs the debug APK, walks the app through the three data states it will actually meet
# (no data, partial, full), then records a short motion clip. Saves screenshots to ./shots.
mkdir -p shots
# Every screenshot is checked for Aeon's own text before it is taken. A negative check ("Access
# needed" absent) passed on the phone's home screen three times; a frame only counts as evidence if
# the app is actually on it. shot_raw exists for the frames that are meant to show another app.
on_app_text() {
  # The focused window is the app, and the app's own text is on screen. Both, because either alone
  # has lied: grepping the UI dump for "Aeon" matched the package name in resource ids on the
  # launcher, so a home screen passed as an app frame.
  adb shell dumpsys window 2>/dev/null | grep -q "mCurrentFocus.*app.helio.aeon" || return 1
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
  sed -E 's/(resource-id|package|content-desc)="[^"]*"//g' /tmp/u.xml > /tmp/u.txt
  grep -qiE 'STEPS|SLEEP|TODAY|HEALTH|Readiness|Workouts|Heart rate' /tmp/u.txt
}
shot() {
  if on_app_text; then echo "shot $1: on Aeon"; else echo "WARN shot $1: NOT on Aeon"; fi
  adb exec-out screencap -p > "shots/$1.png"
}
shot_raw() { adb exec-out screencap -p > "shots/$1.png"; }
find_xy() { # print the centre of the first node whose text contains the argument
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml shots/u.xml >/dev/null 2>&1
  python3 - "$1" <<'PY' > /tmp/xy
import sys,re,xml.etree.ElementTree as E
t=sys.argv[1].lower()
nodes=list(E.parse('shots/u.xml').iter('node'))
exact=[n for n in nodes if t in ((n.get('text') or '').lower(), (n.get('content-desc') or '').lower())]
for n in (exact or nodes):
    if exact or t in (n.get('text') or '').lower() or t in (n.get('content-desc') or '').lower():
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
}
tap_text() { # tap, then settle: for stepping through screens
  find_xy "$1"
  if [ -s /tmp/xy ]; then adb shell input tap $(cat /tmp/xy); echo "tapped $1"; sleep 2; else echo "NOT FOUND: $1"; fi
}
wait_for_text() { # poll the UI dump until the app has drawn its own text. A burst fired at the
  # moment of am start lands entirely before the first card exists: the three first-launch frames
  # were byte-identical blank screens, and no animator scale can slow down an animation that has
  # not begun. The dump costs about a second, so this starts the burst just after the first paint.
  pat=$1
  for i in $(seq 1 30); do
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
    adb pull /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
    if grep -qE "$pat" /tmp/u.xml 2>/dev/null; then echo "app text after poll $i"; return 0; fi
    sleep 0.2
  done
  echo "WARN app text never appeared"; return 1
}
burst() { # consecutive raw frames, numbered. One screencap costs about 0.4s on this AVD, which is
  # longer than the gap between a tap and the frame it causes: the first capture after a tap always
  # showed the previous screen. A burst covers the window instead of guessing where in it to shoot.
  n=$1; tag=$2
  for i in $(seq 1 "$n"); do shot_raw "$(printf '%s-%02d' "$tag" "$i")"; done
}
tap_now() { # tap without the settle: for catching a transition in flight
  find_xy "$1"
  if [ -s /tmp/xy ]; then adb shell input tap $(cat /tmp/xy); echo "tapped $1 (no settle)"; else echo "NOT FOUND: $1"; fi
}
open_settings() { # the settings card is the last card on You, so its centre sits under the floating
  # bar and a tap on it lands on the tab bar instead. The 07-settings-push-1/2 frames came out as two
  # copies of You for exactly that reason: nothing was pushed. Lift the card clear first.
  adb shell input swipe 180 480 180 300 250; sleep 1
  tap_now "Settings and error log"
}
settings_on_screen() { # a push that never happened still leaves frames behind, so check the screen.
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
  if grep -q "Sleep need" /tmp/u.xml; then echo "settings: pushed, on the Settings screen"; else echo "WARN settings: push did not land"; fi
}
launch() { adb shell am force-stop app.helio.aeon; adb shell am start -n app.helio.aeon/app.helio.ui.MainActivity; sleep "${1:-20}"; }

adb logcat -c
adb install -r seedapp/seed-app.apk || exit 1
adb shell pm list packages | grep -i "health" > shots/hc-packages.txt
adb shell dumpsys package com.google.android.apps.healthdata 2>/dev/null | grep -i versionName > shots/hc-version.txt
adb install -r testapk/*.apk
# The calorie permissions are named ..._CALORIES_BURNED. The old list said TOTAL_CALORIES and
# ACTIVE_CALORIES, so both pm grants failed with "Unknown permission" and every emulator frame
# reported those two metrics as "not allowed" while the app was fine. Skin temperature is here
# because the app asks for it now; without it the run cannot tell "not granted" from "not built".
for p in HEART_RATE HEART_RATE_VARIABILITY RESTING_HEART_RATE SLEEP STEPS OXYGEN_SATURATION RESPIRATORY_RATE \
         EXERCISE DISTANCE TOTAL_CALORIES_BURNED ACTIVE_CALORIES_BURNED SKIN_TEMPERATURE; do
  adb shell pm grant app.helio.aeon android.permission.health.READ_$p
  adb shell pm grant app.helio.aeon android.permission.health.WRITE_$p
done 2>&1 | tee shots/grant-log.txt
# The seed runs in the test package, so it needs the write permissions too, including delete.
# The calorie permissions are named ..._CALORIES_BURNED. The old list said TOTAL_CALORIES and
# ACTIVE_CALORIES, so both pm grants failed with "Unknown permission" and every emulator frame
# reported those two metrics as "not allowed" while the app was fine. Skin temperature is here
# because the app asks for it now; without it the run cannot tell "not granted" from "not built".
for p in HEART_RATE HEART_RATE_VARIABILITY RESTING_HEART_RATE SLEEP STEPS OXYGEN_SATURATION RESPIRATORY_RATE \
         EXERCISE DISTANCE TOTAL_CALORIES_BURNED ACTIVE_CALORIES_BURNED SKIN_TEMPERATURE; do
  adb shell pm grant app.helio.aeon.test android.permission.health.WRITE_$p
done 2>&1 | tee -a shots/grant-log.txt

# ---- State 1: Health Connect empty. This is what he sees before the strap is paired. ----
launch 22
shot 01-launch
shot state-1-none-Today
for t in Sleep Age Health You; do tap_text "$t"; shot "state-1-none-$t"; done

# ---- State 2: partial. Sleep, resting HR and heart rate only: no HRV, no SpO2, no
# breathing rate, no steps. This is the shape of data if Zepp shares only some types. ----
adb shell am instrument -w -e mode partial -e class app.helio.SeedHealthConnectTest app.helio.aeon.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee shots/seed-partial-log.txt
adb logcat -d | grep -E "AeonSeed: " | tee shots/seed-partial-result.txt; grep -q "AeonSeed: seeded" shots/seed-partial-result.txt || echo "WARN seed partial produced no seeded line"
launch 22
shot state-2-partial-Today
for t in Sleep Age Health You; do tap_text "$t"; shot "state-2-partial-$t"; done

# ---- State 3: full. Every type the app reads, which is what a correctly configured
# Zepp bridge should give us. ----
adb shell am instrument -w -e mode full -e class app.helio.SeedHealthConnectTest app.helio.aeon.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee shots/seed-full-log.txt
adb logcat -d | grep -E "AeonSeed: " | tee shots/seed-full-result.txt; grep -q "AeonSeed: seeded" shots/seed-full-result.txt || echo "WARN seed full produced no seeded line"
launch 22
# Health Connect permissions cannot be granted with pm grant alone: the app also needs Health
# Connect's own approval, which only its UI gives. Without this the app reports "no access" and
# every frame is the empty state, which is how the previous run lost the full-data frames.
grant_hc() {
  tap_text "Connection details"
  tap_text "Choose permissions"; sleep 4
  tap_text "Get started"; sleep 4
  tap_text "Allow all"; sleep 2
  tap_text "Allow"; sleep 3
  adb shell input keyevent KEYCODE_BACK; sleep 2
  # BACK out of Health Connect lands on the launcher as often as on Aeon, so confirm the screen
  # rather than assuming it. A frame of the home screen must never pass as an app frame.
  on_app_text || launch 10
  if on_app_text; then
    if grep -qi "Access needed" /tmp/u.xml; then echo "WARN on Aeon but still no Health Connect access"; else echo "hc-access: granted"; fi
  else
    echo "WARN: not on Aeon after the grant step"
  fi
}
grant_hc
for t in Today Sleep Age Health You; do tap_text "$t"; sleep 2; shot "04-data-$t"; done
# The info page's way out: a drawn X carrying the content description "Close", in a pinned bar inside
# the status bar inset. Opened from the Health tab, then closed with the control itself, so the frames
# prove the position, the tap target and that the tap lands rather than being argued from code.
tap_text "You"; sleep 2
tap_text "Strap controls"; sleep 2; shot 06-strap
tap_text "Close"; sleep 2
tap_text "Health"; sleep 2
# By name, not by the glyph: the info marks announce what page they open, so the frame that matters
# can be the zones page rather than whichever dot happened to come first on the screen.
# The info page is a sheet now, not a full screen page in a dialog: it dismisses with BACK, and the
# screen behind keeps its scroll position, which is the whole point of the change.
tap_text "About Heart rate"; sleep 2; shot 05-info-close
adb shell input keyevent KEYCODE_BACK; sleep 2; shot 05-info-closed
tap_text "About Heart rate zones"; sleep 2; shot 05-info-zones
adb shell input keyevent KEYCODE_BACK; sleep 2
launch 18   # back to Aeon: the Health tab's "Grant access" row leaves it for Health Connect
shot 03-after-grant
# Scroll each long screen to the bottom: the last card and its footnote must clear the floating
# bar, on any navigation-bar height. This is the check that a mid-scroll screenshot cannot make.
# You is in the list because it is the screen whose last card sits under the bar at rest, and a tap
# aimed at that card landed on the tab bar instead. The other four prove the frame's bottom spacer
# clears the bar; You is the one that has to be shown rather than argued.
for s in Today Health Sleep Age You; do
  tap_text "$s"
  # A frame after every swipe, not only at the end: cards between the top of a screen and its
  # bottom fell between the two shots and could not be checked at all.
  for i in 1 2 3 4 5; do adb shell input swipe 160 500 160 140 180; sleep 1; shot "05-scroll-$s-$i"; done
  sleep 1; shot "05-bottom-$s"
done
# A pass condition that every outcome satisfies is not a check. shot() greps the UI dump for
# the app's own text, so a wrong-screen frame cannot slip through, but tap_text sleeps 2s after
# every tap, so these captures can only ever show the end state and would pass whatever the
# transition did. Use tap_now for anything that moves.
# ---- Motion, at ten times real time so a static capture can catch a transition in flight. The
# first version ran at 5x and used tap_text, which ends with a 2 second settle: both transitions
# were over before the shutter, and the four stills came out byte-identical. These use shot_raw,
# which skips the on-screen check because the check costs the frame; every one is inspected by eye.
adb shell settings put global animator_duration_scale 20
launch 20
# A first appearance, so the reveal has a positive case: cards must be caught arriving. Twenty
# times real time turns the 220ms enter and 40ms stagger into a sequence long enough that a burst
# lands inside it; the earlier version captured three frames before the first card had painted and
# all three came out identical, which proved nothing.
adb shell am force-stop app.helio.aeon
adb shell am start -n app.helio.aeon/app.helio.ui.MainActivity
wait_for_text "STEPS|Readiness|NIGHTS"
burst 12 07-reveal-first-launch
sleep 6; shot_raw "07-reveal-first-launch-settled"
# A screen already seen must arrive complete: no stagger on the way back. Same burst, so a frame
# exists on either side of the moment the reveal would have re-run.
tap_text "Sleep"; sleep 5
tap_now "Today"; wait_for_text "STEPS|Readiness"; burst 8 07-reveal-return-today
sleep 5; shot_raw "07-reveal-return-today-settled"
# One direction, 220 in and 160 out.
tap_now "Health"; wait_for_text "HEART|Heart rate"; burst 8 07-tab-transition
sleep 5
# Settings is a push from the right; the bar answers in place rather than sliding down.
tap_text "You"; sleep 5
# No wait_for_text here: "Sleep need" is the destination screen's own text, so waiting for it means
# bursting after the push has already finished, and all eight frames come out identical to the
# settled screen. Tap, then shoot immediately.
open_settings; burst 8 07-settings-push
sleep 4; settings_on_screen
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell settings put global animator_duration_scale 1

adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" > shots/focus-after-grant.txt
adb shell dumpsys package app.helio.aeon | grep -E "permission.health" > shots/perms.txt
adb logcat -d > shots/logcat.txt
# The app's own log, where a failed read or a missing permission lands. logcat does not carry it.
adb shell run-as app.helio.aeon cat files/aeon.log > shots/aeon-log.txt 2>&1 || echo 'WARN could not read the app log'
cat shots/focus-after-grant.txt

# ---- Motion pass: the stills above are taken with animations off (clean frames). Turn them
# back on and record a short clip of tab changes, because motion cannot be judged from a still.
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
launch 14
adb shell screenrecord --bit-rate 4000000 --time-limit 75 /sdcard/motion.mp4 &
REC=$!
sleep 2
for t in Sleep Health Age You Today; do tap_text "$t"; sleep 2; done
# The settings push, recorded rather than only sampled: the bar fading in place during it is the
# one piece of the design a still cannot judge.
tap_text "You"; sleep 1
adb shell input swipe 180 480 180 300 250; sleep 1
tap_text "Settings and error log"; sleep 4
adb shell input keyevent KEYCODE_BACK; sleep 2
wait $REC
adb pull /sdcard/motion.mp4 shots/motion.mp4 2>&1 | tee shots/motion-pull.txt
ls -l shots/motion.mp4 2>&1 | tee -a shots/motion-pull.txt
true

# ---- Density pass. The card-corner artifact this run fixes never appeared on the 1x CI AVD; it
# showed on a real phone at ~2.75x. Same screens at 2x and 3x, so a corner layer that escapes its
# card has somewhere to show up. Every frame is checked for the app's own text, because a frame
# of the wrong screen proves nothing about a corner.
on_app() { if on_app_text; then echo "on-app: $1"; else echo "WARN not on Aeon: $1"; fi; }
for spec in "960x1920:480:2x" "1440x2880:720:3x"; do
  SZ=${spec%%:*}; REST=${spec#*:}; DN=${REST%%:*}; TAG=${REST#*:}
  adb shell wm size "$SZ"; adb shell wm density "$DN"; sleep 3
  W=${SZ%x*}; H=${SZ#*x}
  launch 10
  on_app "$TAG-top"
  shot "06-${TAG}-Today-top"
  adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/3)) 200; sleep 1
  adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/3)) 200; sleep 2
  shot "06-${TAG}-Today-mid"
  for i in 1 2 3 4 5 6 7 8 9 10; do adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/8)) 120; sleep 1; done
  on_app "$TAG-bottom"
  shot "06-${TAG}-Today-bottom"
  tap_text "Health"; sleep 2; on_app "$TAG-health"; shot "06-${TAG}-Health"
done
# The selected pill's own corner at both ends of the bar. Today is the leftmost position and You the
# rightmost, where the pill used to run parallel to the bar's own curve; a middle tab is the control,
# so a fix at the ends cannot quietly regress the middle. Still at 3x from the loop above.
for t in Today Age You; do tap_text "$t"; sleep 2; shot "09-pill-$t"; done
adb shell wm size reset; adb shell wm density reset; sleep 2

# ---- Glass. The capsule is the only surface in the app that samples what is behind it, so these
# frames put real content directly underneath it: the ring card first, then the movement card, then
# the same bar with the pill on a different destination. A still of a flat translucent strip and a
# still of a real backdrop blur look different here, which is the point of taking them.
tap_text "Today"; sleep 2
adb shell input swipe 160 520 160 320 260; sleep 2; shot 11-glass-over-rings
adb shell input swipe 160 520 160 320 260; sleep 2; shot 11-glass-over-movement
tap_text "Sleep"; sleep 2; shot 11-glass-pill-sleep
tap_text "Today"; sleep 2

# ---- Surface variants. FALLBACK (2) is what ships now: the structural fill ramp stays, the tinted
# sheen and the aurora backdrop do not. Mode 0 is the original glass and mode 1 the full flatten,
# kept here so either can still be captured and compared against what users see. The app reads the
# mode once per process, so each one needs a relaunch.
for mode in 0 1; do
  adb shell settings put global aeon_surface_style $mode
  launch 18
  for s in Today You; do tap_text "$s"; shot "10-mode${mode}-1x-$s"; done
  adb shell input swipe 160 480 160 300 250; sleep 1
  tap_text "Settings and error log"; sleep 2; shot "10-mode${mode}-1x-Settings"
  adb shell input keyevent KEYCODE_BACK; sleep 1
  adb shell wm size 1440x2880; adb shell wm density 720; sleep 3
  launch 12
  for s in Today You; do tap_text "$s"; shot "10-mode${mode}-3x-$s"; done
  adb shell input swipe 480 1400 480 900 250; sleep 1
  tap_text "Settings and error log"; sleep 2; shot "10-mode${mode}-3x-Settings"
  adb shell wm size reset; adb shell wm density reset; sleep 2
done
adb shell settings put global aeon_surface_style 2

# ---- Text at 1.3x. The ring's centre text is sized from its own width, so this is the frame that
# says whether it collides with its caption when the user runs a larger font. This block was lost
# when the 07 motion block was rewritten: the run after that had no 08 frames at all, and their
# absence was the only thing that showed it.
adb shell settings put system font_scale 1.3
launch 22
for t in Today Sleep Age Health You; do tap_text "$t"; sleep 2; shot "08-fontscale-1.3-$t"; done
adb shell settings put system font_scale 1.0
launch 18

# ---- Design variants of Today. Same screen, same seeded day, same three rings; only the treatment
# changes, which is the whole point: he is choosing a look, and every frame here is rendered by the
# real app rather than drawn. The variant is read once per process, so each one needs a relaunch.
for v in 1 2 3 4 5 6 7 8 9 10 11 12; do
  adb shell settings put global aeon_today_variant $v
  launch 14
  on_app "variant-$v"
  shot "12-variant-$v-top"
  adb shell input swipe 160 560 160 320 240; sleep 2
  shot "12-variant-$v-mid"
  # The second screen. A direction that only works when the content happens to be one big score
  # falls apart on Sleep, which has a stage timeline and per-stage rows, so every variant is
  # captured there too.
  tap_text "Sleep"; sleep 2
  shot "13-sleep-variant-$v"
  tap_text "Today"; sleep 1
done
adb shell settings put global aeon_today_variant 0
launch 12
