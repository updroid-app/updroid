#!/usr/bin/env bash
# Called at the end of emulator-test.sh (debug build): UpDroid's own update. The line and
# the notes show, Android's switch is asked for, a download from GitHub that isn't newer is
# refused, and a newer build (NEWER, signed with the same test key) installs over this one
# with the accessibility service still on.
OUT=emulator-out
NEWER=${NEWER:-newer.apk}
PKG=app.updroid
MAIN=$PKG/.MainActivity
SVC=$PKG/$PKG.AutoTapService
fail=0
problem() { echo "::error::$1"; fail=1; }
# The screen's texts and spoken names. uiautomator suspends the service while it reads.
dump() {
  adb shell rm -f /sdcard/ui.xml
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/$1.xml" > /dev/null 2>&1 || : > "$OUT/$1.xml"
  adb exec-out screencap -p > "$OUT/$1.png"
}
shows() { grep -qF "$2" "$OUT/$1.xml" || problem "$1: \"$2\" isn't on the screen"; }
# The middle of a text or spoken name that is $2, or else starts with it, as "x y".
at() {
  python3 - "$OUT/$1.xml" "$2" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
try:
    nodes = list(ET.parse(sys.argv[1]).iter("node"))
except ET.ParseError:
    sys.exit()
names = lambda n: (n.get("text", ""), n.get("content-desc", ""))
want = sys.argv[2]
# The exact one first: Android's prompt can have a title that starts with "Update" too.
hits = [n for n in nodes if want in names(n)] or [n for n in nodes if any(t.startswith(want) for t in names(n))]
if hits:
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", hits[0].get("bounds")))
    print((x1 + x2) // 2, (y1 + y2) // 2)
PY
}
press() { # screen, label
  local spot; spot=$(at "$1" "$2")
  if [ -n "$spot" ]; then adb shell input tap $spot; else problem "$1: no \"$2\" to tap"; fi
  sleep 3
}
code() { adb shell dumpsys package $PKG | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -1; }
# Ends the test, with the details, if UpDroid has crashed: nothing after that would mean anything.
crashed() {
  adb logcat -d -b crash > $OUT/update-crash.txt
  grep -qi 'app\.updroid' $OUT/update-crash.txt || return 0
  cat $OUT/update-crash.txt
  adb logcat -d -s UpDroid > $OUT/update-log.txt; cat $OUT/update-log.txt
  problem "UpDroid crashed during its update (see update-crash.txt)"
  exit 1
}
# Waits up to $2 seconds for a line in UpDroid's log.
logged() {
  for _ in $(seq 1 "$2"); do
    adb logcat -d -s UpDroid | grep -q "$1" && return 0
    crashed; sleep 1
  done
  return 1
}

adb logcat -c
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES default
adb shell am start -W -n $MAIN --es update 9.9
sleep 3
# A small screen or large text puts the line below the edge.
read -r W H < <(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+' | tr 'x\r' '  ')
for _ in 1 2; do adb shell input swipe $((W / 2)) $((H * 3 / 4)) $((W / 2)) $((H / 4)); sleep 1; done
sleep 1
dump update-1-line
shows update-1-line "UpDroid 9.9 Is Available"
press update-1-line "UpDroid 9.9 Is Available"
dump update-2-notes
shows update-2-notes "in UpDroid 9.9"
shows update-2-notes "Second test note."

# Without Android's switch, Update asks for it.
press update-2-notes "Update"
dump update-3-allow
shows update-3-allow "Allow UpDroid to Update Itself"

# With it on, coming back goes on by itself. The published UpDroid isn't newer than
# this build, or has another key, so it must be refused once it's downloaded.
press update-3-allow "Open Settings"
adb exec-out screencap -p > $OUT/update-4-switch.png
adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | tee $OUT/update-4.txt
grep -q 'com.android.settings\|com.google.android.settings\|permissioncontroller' $OUT/update-4.txt || problem "Open Settings didn't open Settings"
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow
adb shell input keyevent KEYCODE_BACK
logged 'downloaded [0-9]* bytes' 60 || problem "nothing was downloaded from GitHub"
logged 'update failed: .*refused' 15 || problem "a download that isn't a newer UpDroid wasn't refused"
sleep 2
dump update-5-refused
shows update-5-refused "Download the Update"
shows update-5-refused "Try Again"

# A real update, from a newer build in place of the download.
before=$(code)
adb shell appops set $PKG ACCESS_RESTRICTED_SETTINGS allow
adb push "$NEWER" /data/local/tmp/newer.apk > /dev/null
adb shell chmod 644 /data/local/tmp/newer.apk
adb shell "run-as $PKG sh -c 'mkdir -p files && cat /data/local/tmp/newer.apk > files/test-update.apk'"
press update-5-refused "Try Again"
sleep 5
crashed
dump update-6-prompt
[ "$(code)" = "$before" ] || problem "the update was installed without asking"
press update-6-prompt "Update"
# Play Protect may ask to scan it, as it has never seen this test build. The test doesn't
# send it: Google shouldn't collect copies of app.updroid signed with a test key.
for _ in 1 2 3 4 5; do
  [ "$(code)" != "$before" ] && break
  dump update-6-protect
  if grep -qF "Install without scanning" $OUT/update-6-protect.xml; then
    # It's the last line of a longer text, not a button of its own.
    read -r x y < <(grep -o '<node[^>]*Install without scanning[^>]*' $OUT/update-6-protect.xml |
      sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' |
      awk '{print int(($1 + $3) / 2), int($4 - ($4 - $2) / 10); exit}')
    adb shell input tap "$x" "$y"
    break
  elif grep -qF "App scan recommended" $OUT/update-6-protect.xml; then
    echo "::notice::Play Protect asked to scan the update"
    press update-6-protect "More details"
  else
    sleep 3
  fi
done
for _ in $(seq 1 30); do [ "$(code)" != "$before" ] && break; sleep 2; done
after=$(code)
echo "version code $before -> $after"
[ "${after:-0}" -gt "${before:-0}" ] || problem "the update wasn't installed"
adb exec-out screencap -p > $OUT/update-7-installed.png

# The accessibility setup must survive it.
adb shell appops get $PKG ACCESS_RESTRICTED_SETTINGS | tee $OUT/update-restricted.txt
grep -qiE 'ignore|deny' $OUT/update-restricted.txt && problem "the update restricted the settings again"
adb shell settings get secure enabled_accessibility_services | tr -d '\r' | grep -qx "$SVC" \
  || problem "the update switched the accessibility service off"
bound=0
for _ in $(seq 1 30); do
  adb shell dumpsys accessibility | grep -q "Bound services:{Service\[label=UpDroid" && { bound=1; break; }
  sleep 2
done
[ $bound = 1 ] || problem "Android didn't start the accessibility service again after the update"
adb shell am start -W -n $MAIN
sleep 3
adb exec-out screencap -p > $OUT/update-8-after.png
adb logcat -d -s UpDroid > $OUT/update-log.txt; cat $OUT/update-log.txt
crashed
exit $fail
