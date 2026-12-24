#!/usr/bin/env bash
# Called at the end of emulator-test.sh (debug build), for a newer UpDroid: the line and the
# notes show, and Update opens updroid.app without installing or downloading anything.
OUT=emulator-out
PKG=app.updroid
MAIN=$PKG/.MainActivity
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
# The exact one first: a note can start with the same word.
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
# Ends the test, with the details, if UpDroid has crashed: nothing after that would mean anything.
crashed() {
  adb logcat -d -b crash > $OUT/update-crash.txt
  grep -qi 'app\.updroid' $OUT/update-crash.txt || return 0
  cat $OUT/update-crash.txt
  adb logcat -d -s UpDroid > $OUT/update-log.txt; cat $OUT/update-log.txt
  problem "UpDroid crashed while offering an update (see update-crash.txt)"
  exit 1
}
# The first opening asked GitHub for real. Only a warning: GitHub limits how often a CI machine may ask.
adb shell run-as $PKG cat shared_prefs/updroid.xml | grep -q 'update.checked' \
  || echo "::warning::GitHub gave no answer about new versions"
adb logcat -c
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

# Android logs what an app opens, with only the start of the address.
press update-2-notes "Update"
# Chrome's first start can take a slow emulator a while: wait up to a minute for it.
left=0
for _ in $(seq 1 30); do
  adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" > $OUT/update-3.txt
  if [ -s $OUT/update-3.txt ] && ! grep -q 'app\.updroid/' $OUT/update-3.txt; then left=1; break; fi
  sleep 2
done
cat $OUT/update-3.txt
sleep 2
adb exec-out screencap -p > $OUT/update-3-site.png
adb logcat -d > $OUT/update-3-logcat.txt
adb logcat -d -s ActivityTaskManager | grep 'START u0' | tee $OUT/update-3-opened.txt
grep -q 'act=android.intent.action.VIEW dat=https://updroid.app/' $OUT/update-3-opened.txt || problem "Update didn't open updroid.app"
[ $left = 1 ] || problem "nothing opened over UpDroid within a minute (see update-3-logcat.txt)"
adb logcat -d -s UpDroid > $OUT/update-log.txt; cat $OUT/update-log.txt
crashed
exit $fail
