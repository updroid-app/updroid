#!/usr/bin/env bash
# Runs inside an emulator job: the Play version (debug build). Nothing may run before
# Agree, Not Now must leave a working list of shortcuts, and Check All must go through
# three spots only.
set -x
OUT=emulator-out
PKG=app.updroid.dev
MAIN=$PKG/app.updroid.MainActivity
SVC=$PKG/app.updroid.AutoTapService
mkdir -p $OUT
. "$(dirname "$0")/emulator-google-updates.sh"
adb wait-for-device
adb shell getprop ro.build.fingerprint > $OUT/device.txt
sleep 60 # let the freshly booted emulator settle
{ set +x; } 2>/dev/null
wait_for_google_updates | tee $OUT/google-apps.txt
set -x
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
adb install -r app/build/outputs/apk/play/debug/app-play-debug.apk
set +x
fail=0
problem() { echo "::error::$1"; fail=1; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
# The screen's text. Only while the service is off: uiautomator suspends it.
dump() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null && adb pull /sdcard/ui.xml "$OUT/$1.xml" > /dev/null
  shot "$1"
}
shows() { grep -q "text=\"$2\"" "$OUT/$1.xml" || problem "$1: \"$2\" isn't on the screen"; }
hides() { ! grep -q "text=\"$2\"" "$OUT/$1.xml" || problem "$1: \"$2\" shouldn't be on the screen"; }
# The middle of a text in a saved screen, as "x y".
at() {
  python3 - "$OUT/$1.xml" "$2" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
for n in ET.parse(sys.argv[1]).iter("node"):
    if n.get("text") == sys.argv[2]:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
}
tap() { [ -n "$1" ] && adb shell input tap $1; sleep 3; }
prefs() { adb shell run-as $PKG cat shared_prefs/updroid.xml 2>/dev/null; }

# 1. The first screen asks.
adb shell am start -W -n $MAIN --ez green true; sleep 3
dump 1-consent
shows 1-consent "Let UpDroid Tap for You"
shows 1-consent "Not Now"
AGREE=$(at 1-consent Agree)
[ -n "$AGREE" ] || problem "no Agree button"

# The privacy policy, at the bottom of the screen, opens in the browser. Google Play requires the link.
shows 1-consent "Privacy Policy"
PRIVACY=$(at 1-consent "Privacy Policy")
H=$(adb shell wm size | tail -1 | grep -oE 'x[0-9]+' | tr -d 'x\r')
[ "${PRIVACY#* }" -gt $((H * 85 / 100)) ] || problem "Privacy Policy isn't at the bottom of the screen"
adb logcat -c
[ -n "$PRIVACY" ] && tap_opens_chrome "$PRIVACY" $OUT/privacy.txt || problem "nothing opened over UpDroid after Privacy Policy"
sleep 2; shot 1-privacy
# Android logs what an app opens, with only the start of the address.
adb logcat -d -s ActivityTaskManager | grep 'START u0' | tee $OUT/privacy-opened.txt
grep -q 'act=android.intent.action.VIEW dat=https://updroid.app/' $OUT/privacy-opened.txt \
  || problem "Privacy Policy didn't open updroid.app"
adb shell am start -W -n $MAIN; sleep 3
dump 1-consent-again
shows 1-consent-again "Let UpDroid Tap for You"

# 2. Not Now: one list of five shortcuts and a quiet way back.
tap "$(at 1-consent 'Not Now')"
dump 2-not-now
for t in "System Update" "Google Play System Update" "Google System Services" "Play Store" "App Updates" \
         "Turn On Check All"; do shows 2-not-now "$t"; done
hides 2-not-now "Check Yourself"
hides 2-not-now "Check All"
hides 2-not-now "Never checked"
LINK=$(at 2-not-now "Turn On Check All")

# 3. It isn't asked again, and the service refuses to run even when it's switched on.
adb shell am force-stop $PKG
sleep 3 # closing an app switches its service off, a moment later
switch_on() {
  adb shell settings put secure enabled_accessibility_services $SVC
  adb shell settings put secure accessibility_enabled 1
}
bound() { adb shell dumpsys accessibility | grep -q "Bound services:{Service\[label=UpDroid"; }
# On, and still on a moment later.
stays_on() {
  bound || switch_on
  for i in $(seq 1 30); do
    bound && sleep 3 && bound && return
    if [ $((i % 5)) -eq 0 ]; then
      adb shell settings put secure enabled_accessibility_services null; sleep 1
      switch_on
    fi
    sleep 2
  done
  problem "the accessibility service wasn't bound"
}
stays_on
adb logcat -c
adb shell am start -W -n $MAIN --ez autorun true
sleep 15
shot 3-refused
adb logcat -d -s UpDroid:I | grep -q '== ' && problem "a run started without consent"
prefs | grep -q 'run.time' && problem "a run was saved without consent"

# 4. The link asks again; Agree goes to the main screen, as the service is already on.
tap "$LINK"; shot 4-asked-again
stays_on
tap "$AGREE"; shot 5-agreed
prefs | grep -q 'name="consent" value="true"' || problem "Agree wasn't saved"

# 5. Check All goes through three spots.
adb shell am start -W -n $MAIN --ez autorun true
for i in $(seq 1 40); do
  sleep 4
  prefs | grep -q 'run.time' && break
  shot "run-$(printf %02d "$i")"
done
sleep 3
shot 6-done
adb logcat -d -s UpDroid > $OUT/updroid-log.txt
grep ' == ' $OUT/updroid-log.txt | sed 's/.*== //' | tr -d '\r' > $OUT/spots.txt
printf '%s\n' "Google Play System Update" "Google System Services" "App Updates" | diff - $OUT/spots.txt \
  || problem "Check All didn't go through exactly the three spots"
grep -q 'done in' $OUT/updroid-log.txt || problem "Check All didn't finish"
grep -q 'ERROR' $OUT/updroid-log.txt && problem "the log has an ERROR line"

# 6. The screen after it, in two groups. Last: this switches the service off.
dump 7-main
shows 7-main "Check Yourself"
grep -q 'Never checked' "$OUT/7-main.xml" && problem "the rows didn't update after Check All"
grep -q 'Needs you\|Just now\|min\. ago' "$OUT/7-main.xml" || problem "no row shows a result after Check All"
shows 7-main "Profile › Settings › About"

# 7. On another maker's phone there's no consent screen, so the privacy policy is linked there too.
# The link does what the consent screen's does, which step 1 opened.
adb shell am start -W -n $MAIN --es maker Samsung; sleep 3
dump 8-other-maker
shows 8-other-maker "Pixel Only for Now"
hides 8-other-maker "Check All"
shows 8-other-maker "Privacy Policy"
LINK=$(at 8-other-maker "Privacy Policy")
[ "${LINK#* }" -gt $((H * 85 / 100)) ] || problem "Privacy Policy isn't at the bottom of the Pixel-only screen"
adb logcat -c -b main,system
tap "$LINK"; sleep 5; shot 8-privacy
adb logcat -d -s ActivityTaskManager | grep 'START u0' | tee $OUT/privacy-opened-other-maker.txt
grep -q 'act=android.intent.action.VIEW dat=https://updroid.app/' $OUT/privacy-opened-other-maker.txt \
  || problem "Privacy Policy didn't open updroid.app from the Pixel-only screen"
adb logcat -d -b crash > $OUT/crash.txt; cat $OUT/crash.txt
grep -qi 'app\.updroid' $OUT/crash.txt && problem "UpDroid crashed (see crash.txt)"
exit $fail
