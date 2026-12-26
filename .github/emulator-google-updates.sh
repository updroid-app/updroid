# Sourced by the emulator tests. A new emulator updates its own Google apps in its first
# minutes: the Play Store first, Google Play services about a minute later. While an app is
# being installed, Android refuses to open it ("Package ... is currently frozen!"), which
# fails a test that UpDroid had no part in.

# When each Google app the tests open was last installed.
google_versions() {
  local p
  for p in com.google.android.gms com.android.vending com.android.chrome; do
    echo "$p $(adb shell dumpsys package $p | grep -m2 -E 'versionName|lastUpdateTime' | tr -s ' \r\n' ' ')"
  done
}

# Waits until none of them has changed for 75 seconds (5 minutes at most), then wakes the screen.
# That is longer than the gap between the two updates, and than an install takes.
wait_for_google_updates() {
  local before now start=$SECONDS since=$SECONDS
  before=$(google_versions)
  while [ $((SECONDS - since)) -lt 75 ]; do
    if [ $((SECONDS - start)) -ge 300 ]; then
      echo "::warning::the emulator's Google apps were still updating after 5 minutes"
      break
    fi
    sleep 5
    now=$(google_versions)
    if [ "$now" != "$before" ]; then
      echo "after $((SECONDS - start)) s:"; diff <(echo "$before") <(echo "$now")
      before=$now; since=$SECONDS
    fi
  done
  echo "waited $((SECONDS - start)) s for the emulator's Google apps"
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard
}

# Taps $1 ("x y"), which should open Chrome over UpDroid, and saves the app in front to $2.
# Fails if UpDroid is still in front after a minute: Chrome's first start can take a slow
# emulator a while. Taps again only when Android's log says Chrome was being updated: Check All's
# own "Update all" can start that, long after wait_for_google_updates.
tap_opens_chrome() {
  local try i seen now
  for try in 1 2 3; do
    seen=$(chrome_updates)
    adb shell input tap $1
    for i in $(seq 1 30); do
      sleep 2
      adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" > "$2"
      if [ -s "$2" ] && ! grep -qE 'app\.updroid(\.dev)?/' "$2"; then return 0; fi
      now=$(chrome_updates)
      [ "$now" -gt "$seen" ] && break
    done
    [ "$now" -gt "$seen" ] || return 1
    echo "::warning::Chrome was being updated when UpDroid opened it (try $try)"
    sleep 20
  done
  return 1
}
# How often Android refused to open Chrome because it was being installed, or closed it to install it.
chrome_updates() {
  adb logcat -d -s ActivityManager:I \
    | grep -cE 'Package com\.android\.chrome is currently frozen|Force stopping com\.android\.chrome .*installPackageLI'
}
