#!/usr/bin/env bash
# Runs inside an emulator job: install the build, switch auto-tap on,
# run Check All, and collect the report plus a screenshot of each step.
set -x
OUT=emulator-out
mkdir -p $OUT
. "$(dirname "$0")/emulator-google-updates.sh"
adb wait-for-device
adb shell getprop ro.build.fingerprint > $OUT/device.txt
adb shell wm size >> $OUT/device.txt
# Larger text when the job asks for it (FONT_SCALE, 1.0 by default).
adb shell settings put system font_scale "${FONT_SCALE:-1.0}"
# Let the freshly booted emulator settle, so 'isn't responding' popups
# from its own apps don't cover the screens, and finish updating its Google apps.
# (The other-maker job never opens them.)
sleep 60
{ set +x; } 2>/dev/null
[ -n "${MAKER:-}" ] || wait_for_google_updates | tee $OUT/google-apps.txt
set -x
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
# RELEASE=1 tests the shrunk, signed release APK (APK=its path) the way a person
# would: it has no test hook, so the run starts from the Check All button.
RELEASE=${RELEASE:-0}
APK=${APK:-app/build/outputs/apk/sideload/debug/app-sideload-debug.apk}
adb install -r "$APK"
# MAKER (debug build only) makes UpDroid treat the emulator as that maker's
# phone: it should show only "Pixel Only for Now" and start no run.
MAKER=${MAKER:-}
# GREEN=1 (debug build only) hides the wallpaper colors, so UpDroid shows its green.
GREEN=${GREEN:-}
# Pictures of UpDroid's screen in green, light and dark (shot-green-*.png). Fails
# if the background isn't the green palette's, or the row icons' circles aren't green
# (the button can be pushed off a small screen by long rows).
green_shots() {
  local mode night bg icon bad=0
  for mode in light:no:F7F9F6:D0ECD6 dark:yes:121412:0F5223; do
    IFS=: read -r mode night bg icon <<< "$mode"
    adb shell cmd uimode night "$night"
    sleep 5
    adb exec-out screencap -p > "$OUT/shot-green-$mode.png"
    adb exec-out screencap > "$OUT/screen.raw"
    python3 - "$OUT/screen.raw" "$bg" "$icon" "$MAKER" <<'PY' || { echo "::error::the green colors are wrong ($mode)"; bad=1; }
import struct, sys
raw = open(sys.argv[1], "rb").read()
w, h = struct.unpack("<II", raw[:8])
px = raw[len(raw) - w * h * 4:]
# A point in the right margin, beside the rows.
i = (h // 5 * w + w - 10) * 4
bg = px[i:i + 3].hex().upper()
want = bytes.fromhex(sys.argv[3])
icons = sum(px[j:j + 3] == want for j in range(0, len(px), 4))
print(f"background {bg}, expected {sys.argv[2]}; {icons} icon pixels")
sys.exit(bg != sys.argv[2] or (not sys.argv[4] and icons < 1000))
PY
    rm -f "$OUT/screen.raw"
  done
  adb shell cmd uimode night no
  return $bad
}
# Open the app once so it leaves the "never launched" state.
adb shell am start -W -n app.updroid/.MainActivity ${MAKER:+--es maker "$MAKER"} ${GREEN:+--ez green true}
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
# Room for the whole run: the emulator action's own try at this can fail while the
# emulator starts, and the release run's report is read from the log.
adb logcat -G 16M || echo "::warning::the log's size couldn't be set, so its start may get lost"
adb logcat -c
# A different version after the run can explain a page that didn't open.
google_versions | sed 's/^/before: /' | tee -a $OUT/google-apps.txt
if [ -n "$MAKER" ]; then
  set +x
  fail=0
  problem() { echo "::error::$1"; fail=1; }
  # The service must be on, or "no run started" would prove nothing.
  grep -q "Bound services:{Service\[label=UpDroid" $OUT/a11y.txt \
    || problem "the accessibility service wasn't bound, so the check proves nothing"
  # Ask for a run through the debug hook; the service should refuse it.
  adb shell am start -W -n app.updroid/.MainActivity --es maker "$MAKER" --ez autorun true
  sleep 20
  adb exec-out screencap -p > $OUT/shot-other-maker.png
  adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | tee $OUT/activities.txt
  grep -q 'app\.updroid/' $OUT/activities.txt || problem "UpDroid isn't in front: something opened another screen"
  adb shell run-as app.updroid cat shared_prefs/updroid.xml > $OUT/prefs.xml 2>/dev/null || true
  grep -q "test.maker\">$MAKER<" $OUT/prefs.xml || problem "the pretend maker wasn't saved"
  grep -q 'run.time' $OUT/prefs.xml && problem "a Check All run started"
  adb logcat -d -s UpDroid > $OUT/updroid-log.txt
  # Run report lines are the only things UpDroid logs at Info.
  grep -q -E ' I UpDroid *:|^I/UpDroid' $OUT/updroid-log.txt && problem "UpDroid logged a run (see updroid-log.txt)"
  if [ -n "$GREEN" ]; then green_shots || fail=1; fi
  # Read the screen's text last: uiautomator switches the service off.
  adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml $OUT/ui.xml
  grep -q 'Pixel Only for Now' $OUT/ui.xml || problem "the screen doesn't say Pixel Only for Now"
  grep -q 'Check All' $OUT/ui.xml && problem "the screen still shows Check All"
  # The privacy policy is linked at the bottom of the screen.
  python3 - $OUT/ui.xml <<'PY' || problem "Privacy Policy isn't at the bottom of the screen"
import re, sys
import xml.etree.ElementTree as ET
nodes = list(ET.parse(sys.argv[1]).iter("node"))
box = lambda n: list(map(int, re.findall(r"\d+", n.get("bounds"))))
height = max(box(n)[3] for n in nodes)
links = [box(n) for n in nodes if n.get("text") == "Privacy Policy"]
print("Privacy Policy:", links, "of", height)
sys.exit(len(links) != 1 or (links[0][1] + links[0][3]) / 2 < height * 0.85)
PY
  # A newer UpDroid is offered here too, with its notes.
  adb shell am start -W -n app.updroid/.MainActivity --es update 9.9
  sleep 3
  adb exec-out screencap -p > $OUT/shot-other-maker-update.png
  adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml $OUT/ui-update.xml
  line=$(python3 - $OUT/ui-update.xml <<'PY'
import re, sys
import xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).iter("node"):
    if n.get("text", "").startswith("UpDroid 9.9 Is Available"):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
)
  if [ -n "$line" ]; then
    adb shell input tap $line; sleep 3
    adb exec-out screencap -p > $OUT/shot-other-maker-notes.png
    adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml $OUT/ui-notes.xml
    grep -q 'in UpDroid 9.9' $OUT/ui-notes.xml || problem "the new version's notes didn't open"
  else
    problem "the screen doesn't offer the new version"
  fi
  adb shell am start -W -n app.updroid/.MainActivity --es update "''"
  adb logcat -d -b crash > $OUT/crash.txt; cat $OUT/crash.txt
  grep -qi 'app\.updroid' $OUT/crash.txt && problem "UpDroid crashed (see crash.txt)"
  # Back to the real maker, so nothing else on this emulator is affected.
  adb shell am start -W -n app.updroid/.MainActivity --es maker ""
  exit $fail
fi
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
google_versions | sed 's/^/after: /' | tee -a $OUT/google-apps.txt
adb logcat -d > $OUT/logcat.txt
adb logcat -d -s UpDroid > $OUT/updroid-log.txt
green_bad=0
if [ -n "$GREEN" ]; then green_shots || green_bad=1; fi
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
fail=$green_bad
problem() { echo "::error::$1"; fail=1; }
grep -q '^NO REPORT' $OUT/report.txt && problem "no Check All report was saved"
grep -q 'ERROR' $OUT/report.txt && problem "the report has an ERROR line"
grep -q 'done in' $OUT/report.txt || problem "Check All didn't finish"
[ "$(adb shell pidof system_server | tr -d '\r')" = "$SYS_PID" ] \
  || problem "the emulator's Android restarted during the run (an emulator problem, not UpDroid's)"
grep -qi 'app\.updroid' $OUT/crash.txt && problem "UpDroid crashed (see crash.txt)"
# System Update is the one spot the emulator can check all the way.
# (The saved report starts each line with a time; the log doesn't.)
grep -q '== System Update$' $OUT/report.txt \
  || problem "the report's start is missing (the emulator lost part of its log?)"
awk '/^( *[0-9.]+s  )?== System Update$/ {on=1; next} /^( *[0-9.]+s  )?== / {on=0} on' $OUT/report.txt \
  | grep -q 'check finished' || problem "System Update's check didn't finish"

# Opening UpDroid from the home screen during a run stops the run. (Debug build only:
# it needs the autorun hook. After everything above, as it replaces the saved report.)
if [ "$RELEASE" != 1 ]; then
  count() { adb logcat -d -s UpDroid:I | grep -c "$1"; }
  pages=$(count 'on screen:'); stops=$(count 'stopped in')
  adb shell am start -W -n app.updroid/.MainActivity --ez autorun true
  for i in $(seq 1 20); do [ "$(count 'on screen:')" -gt "$pages" ] && break; sleep 1; done
  # A slow emulator can open the run's next page over UpDroid: then try again.
  for i in 1 2 3; do
    adb shell input keyevent KEYCODE_HOME
    # A slow emulator takes a while to show the home screen, and UpDroid must see it.
    for _ in $(seq 1 10); do
      adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -qi launcher && break
      sleep 1
    done
    sleep 2
    adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.updroid/.MainActivity
    sleep 3
    [ "$(count 'stopped in')" -gt "$stops" ] && break
  done
  adb logcat -d -s UpDroid > $OUT/updroid-log-stop.txt
  adb exec-out screencap -p > $OUT/shot-stopped.png
  [ "$(count 'stopped in')" -gt "$stops" ] || problem "opening UpDroid from the home screen didn't stop the run"
  adb logcat -d -b crash | grep -qi 'app\.updroid' && problem "UpDroid crashed when opened during a run"
fi

# The rows must show the results without UpDroid being restarted. After the run checks: uiautomator
# switches the service off.
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml $OUT/ui.xml
grep -q 'Never checked' $OUT/ui.xml && problem "the rows didn't update after Check All"
grep -q 'Needs you\|Just now\|min\. ago' $OUT/ui.xml || problem "no row shows a result after Check All"

# A newer UpDroid (UPDATE=1; debug build only, as it needs the update hook).
if [ -n "${UPDATE:-}" ] && [ "$RELEASE" != 1 ]; then
  bash .github/emulator-update-test.sh || fail=1
fi
exit $fail
