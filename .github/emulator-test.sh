#!/usr/bin/env bash
# Runs inside an emulator job: install the build, switch auto-tap on,
# run Check All, and collect the report plus a screenshot of each step.
set -x
OUT=emulator-out
mkdir -p $OUT
adb wait-for-device
adb shell getprop ro.build.fingerprint > $OUT/device.txt
adb shell wm size >> $OUT/device.txt
# Larger text when the job asks for it (FONT_SCALE, 1.0 by default).
adb shell settings put system font_scale "${FONT_SCALE:-1.0}"
# Let the freshly booted emulator settle, so 'isn't responding' popups
# from its own apps don't cover the screens.
sleep 60
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
# RELEASE=1 tests the shrunk, signed release APK (APK=its path) the way a person
# would: it has no test hook, so the run starts from the Check All button.
RELEASE=${RELEASE:-0}
APK=${APK:-app/build/outputs/apk/sideload/debug/app-sideload-debug.apk}
adb install -r "$APK"
# Open the app once so it leaves the "never launched" state.
adb shell am start -W -n app.updroid/.MainActivity
sleep 3
adb shell settings put secure enabled_accessibility_services app.updroid/app.updroid.AutoTapService
adb shell settings put secure accessibility_enabled 1
# (No uiautomator here: it suspends every other accessibility service.)
adb shell settings get secure enabled_accessibility_services
# Wait until Android has bound the service (enabled alone is not enough).
for i in $(seq 1 30); do
  adb shell dumpsys accessibility | grep -q "Bound services:{Service\[label=UpDroid" && break
  # Switch it off and on again every 10 seconds until Android binds it.
  if [ $((i % 5)) -eq 0 ]; then
    adb shell settings put secure enabled_accessibility_services null
    sleep 1
    adb shell settings put secure enabled_accessibility_services app.updroid/app.updroid.AutoTapService
    adb shell settings put secure accessibility_enabled 1
  fi
  sleep 2
done
adb shell dumpsys accessibility > $OUT/a11y.txt || true
adb shell dumpsys package app.updroid | grep -i -A3 "accessib\|AutoTap" >> $OUT/a11y.txt || true
cat $OUT/a11y.txt
# Android's own process: if its id changes, the emulator restarted during the run.
SYS_PID=$(adb shell pidof system_server | tr -d '\r')
adb logcat -c
if [ "$RELEASE" = 1 ]; then
  adb shell am start -W -n app.updroid/.MainActivity
  sleep 3
  adb exec-out screencap -p > $OUT/shot-00.png
  # Move focus down to the last control on the screen (Check All), then press it.
  for i in $(seq 1 15); do adb shell input keyevent KEYCODE_DPAD_DOWN; done
  adb shell input keyevent KEYCODE_DPAD_CENTER
else
  adb shell am start -W -n app.updroid/.MainActivity --ez autorun true
fi
finished() {
  if [ "$RELEASE" = 1 ]; then adb logcat -d -s UpDroid:I | grep -q -E '(done|stopped) in'
  else adb shell run-as app.updroid cat shared_prefs/updroid.xml 2>/dev/null | grep -q 'run.time'; fi
}
for i in $(seq 1 40); do
  sleep 4
  finished && break
  adb exec-out screencap -p > $OUT/shot-$(printf %02d $i).png
  adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" >> $OUT/activities.txt
done
adb exec-out screencap -p > $OUT/shot-end.png
adb logcat -d -t 3000 > $OUT/logcat.txt
adb logcat -d -s UpDroid > $OUT/updroid-log.txt
adb logcat -d -b crash > $OUT/crash.txt; cat $OUT/crash.txt
if [ "$RELEASE" = 1 ]; then
  # A release build can't be read with run-as: its log is the report.
  sed -n 's/^.*UpDroid *: //p' $OUT/updroid-log.txt > $OUT/report.txt
  [ -s $OUT/report.txt ] || echo "NO REPORT" > $OUT/report.txt
else
  adb shell run-as app.updroid cat shared_prefs/updroid.xml > $OUT/prefs.xml
  python3 - <<'PY'
import re, html
s = open("emulator-out/prefs.xml").read()
m = re.search(r'name="report">(.*?)</string>', s, re.S)
open("emulator-out/report.txt", "w").write(html.unescape(m.group(1)) if m else "NO REPORT\n" + s)
PY
fi
cat $OUT/report.txt

# The run fails when UpDroid itself went wrong. The emulator has no Google
# account, so most spots end as "Needs you": that alone isn't a failure.
set +x
fail=0
problem() { echo "::error::$1"; fail=1; }
grep -q '^NO REPORT' $OUT/report.txt && problem "no Check All report was saved"
grep -q 'ERROR' $OUT/report.txt && problem "the report has an ERROR line"
grep -q 'done in' $OUT/report.txt || problem "Check All didn't finish"
[ "$(adb shell pidof system_server | tr -d '\r')" = "$SYS_PID" ] \
  || problem "the emulator's Android restarted during the run (an emulator problem, not UpDroid's)"
grep -qi 'app\.updroid' $OUT/crash.txt && problem "UpDroid crashed (see crash.txt)"
# System Update is the one spot the emulator can check all the way.
# (The saved report starts each line with a time; the log doesn't.)
awk '/^( *[0-9.]+s  )?== System Update$/ {on=1; next} /^( *[0-9.]+s  )?== / {on=0} on' $OUT/report.txt \
  | grep -q 'check finished' || problem "System Update's check didn't finish"
exit $fail
