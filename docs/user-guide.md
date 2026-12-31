# UpDroid User Guide

UpDroid works on Pixel phones with Android 13 or later. On a phone from another maker, it shows "Pixel Only for Now", tells you about new versions of itself, and links to the privacy policy.

## Contents

1. [Install](#install)
2. [Set up auto-tap](#set-up-auto-tap)
3. [Check All](#check-all)
4. [Rows](#rows)
5. [Update UpDroid](#update-updroid)
6. [Uninstall](#uninstall)

## Install

1. On your phone, download [UpDroid.apk](https://github.com/updroid-app/updroid/releases/download/latest/UpDroid.apk).
2. Open the download. If asked, allow installs from your browser.
3. Tap **Install**. If Play Protect warns, tap **More details** > **Install anyway**.

Each release has a `SHA256SUMS.txt` file (`SHA256SUMS` up to 1.6) to check the download against. Releases after 1.1 also carry [signed proof](https://github.com/updroid-app/updroid#getting-it-on-your-phone) that GitHub built them from the public code.

UpDroid is registered with Google under [Android developer verification](https://developer.android.com/developer-verification).

## Set up auto-tap

Android locks the accessibility switch for apps installed outside the Play Store. UpDroid walks you through three steps.

1. **Try Turning On UpDroid.** Tap **Turn On Auto-Tap**, then **Open Accessibility**. Tap UpDroid and switch it on. Android shows "Restricted setting". Tap **OK**.
2. **Allow Restricted Settings.** Tap **Open App Info**, then **⋮** (top right) > **Allow restricted settings**. Confirm with your fingerprint or PIN.
3. **Turn On UpDroid.** Tap **Open Accessibility**, then UpDroid, and switch it on.

You only do this once.

UpDroid's colors follow your wallpaper, so yours may look different from these pictures.

<img src="../site/images/guide/setup-light.webp" data-light="../site/images/guide/setup-light.webp" data-dark="../site/images/guide/setup-dark.webp" width="300" height="669" alt="UpDroid's Turn On Auto-Tap screen with three steps: Try Turning On UpDroid with Open Accessibility, Allow Restricted Settings with Open App Info, and Turn On UpDroid with Open Accessibility.">

## Check All

Tap **Check All**. UpDroid opens each update screen in turn, presses its check button, waits for the result, and presses install or Update when it finds one.

- A card shows the progress. Tap its **X** to stop, or just open UpDroid again.
- With TalkBack on, UpDroid says each step and how the run ended.
- System updates download only on Wi-Fi or another unmetered network.
- UpDroid never restarts your phone. If an update needs a restart, it's left to you.

<img src="../site/images/guide/progress-light.webp" data-light="../site/images/guide/progress-light.webp" data-dark="../site/images/guide/progress-dark.webp" width="300" height="669" alt="The progress card, 1/5 System Update, at the top of Google's Checking for update screen.">

## Rows

Each row shows the version and when it was last checked.

- **Needs you** (red): UpDroid couldn't finish that one. The row shows the path to tap.
- **Sign in to Play**: sign in to the Play Store, then run Check All again.
- Tap a row to open that update screen yourself. A row tap never presses anything.

<img src="../site/images/guide/main-done-light.webp" data-light="../site/images/guide/main-done-light.webp" data-dark="../site/images/guide/main-done-dark.webp" width="300" height="669" alt="UpDroid after Check All: System Update, Google Play System Update, Google System Services, Play Store, and App Updates, each checked just now with a tick.">

UpDroid reads update screens in English and Spanish. In other languages, every row ends as Needs you.

## Update UpDroid

When a newer UpDroid is out, a line under **Check All** says so. UpDroid looks for one when you open it, once a day.

1. Tap the line to read what's new, then tap **Update**. It opens [updroid.app](https://updroid.app).
2. Download UpDroid there, and open the download.
3. Tap **Update**. If Play Protect asks to scan the app, tap **Scan app**. Your settings stay.

UpDroid 1.3 downloads the new version itself. Tap **Update**, allow it to install apps when Android asks, and confirm.

UpDroid 1.2 and earlier don't tell you. To update those, [install](#install) the newest version over them.

## Uninstall

Settings > Apps > UpDroid > **Uninstall**.
