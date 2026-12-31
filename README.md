# UpDroid

Website: [updroid.app](https://updroid.app). The [user guide](docs/user-guide.md), [privacy policy](docs/privacy.md), and [support](docs/support.md) pages are in [docs/](docs/).

One screen for every update spot on a Pixel, and a **Check All** button that goes
through them for you:

1. System update
2. Google Play system update
3. Google system services
4. Play Store (updating the Play Store app itself)
5. App updates

**Check All** opens each page in turn and presses its check button, using an
accessibility service. It only does this during a run you start. When a check finds
an update, it starts installing it, including components listed under
System services > "Available updates" (it opens each one's Play page and taps Update). System updates
download only on an unmetered network (usually Wi-Fi). It never restarts the phone: if a restart is
needed, it leaves that to you. To stop a run, tap the X on the progress card or open UpDroid.

When a page didn't work out, its row turns red ("Needs you") with the path to tap.
Tap any row to open that page as a shortcut (UpDroid taps through menus where there's no
direct link, such as Play Store > About). Rows never run a check; only Check All does.

UpDroid goes online only to check for its own new version, and sends nothing about you
(see [Privacy](#privacy)). When there is one, a line under Check All opens its release notes, and
Update opens updroid.app, where you download it. (1.3 downloaded and installed it itself.) UpDroid 1.2
and earlier don't have this and have no internet permission.
It understands English and Spanish pages; in other languages every row ends as "Needs you".

UpDroid needs Android 13 or later. Its colors follow your wallpaper (Material You), or are green on a phone
without wallpaper colors.

UpDroid works on Pixel phones only for now. On a phone from another maker it shows "Pixel Only for
Now", tells you about new versions of itself, and links to the privacy policy. Support for other Android phones is coming, Samsung first.

## Getting it on your phone

### Option A: Download a release
1. On your phone, open the [**latest** release](https://github.com/updroid-app/updroid/releases/tag/latest)
   and download **UpDroid.apk**. (The [releases list](https://github.com/updroid-app/updroid/releases)
   has every version, and [CHANGELOG.md](CHANGELOG.md) says what changed.)
2. Tap the `.apk`, allow installs from that app when asked, then **Install**.
   If Play Protect warns, tap **More details > Install anyway**.

GitHub builds and tests UpDroid on every change (the **Actions** tab). It publishes a
tagged version once the owner approves it. Each release has a `SHA256SUMS.txt` file
(`SHA256SUMS` up to 1.6) to check the download against.

Releases after 1.1 also carry build provenance: signed proof that GitHub built the APK from this
repository. To check a download with the [GitHub CLI](https://cli.github.com):
`gh attestation verify UpDroid.apk --repo updroid-app/updroid`

UpDroid (`app.updroid`) and its signing key are registered with Google under
[Android developer verification](https://developer.android.com/developer-verification).

### Option B: Android Studio on your computer
1. Install Android Studio and open this folder with **File > Open**.
2. On the phone: Settings > About phone > tap **Build number** 7 times, then
   Settings > System > Developer options > turn on **USB debugging**.
3. Plug the phone in, pick it at the top of Android Studio, and press ▶ Run.

A build from Android Studio is signed with a different key than the released APK, so it won't
install over a released UpDroid (uninstall that first), and vice versa.

## One-time setup for auto-tap
Android locks the accessibility switch for apps installed outside the Play Store, so:
1. Open UpDroid and tap **Turn On Auto-Tap**, then **Open Accessibility**. Tap UpDroid and try to
   switch it on. Android shows a "Restricted setting" popup; tap OK. (This step is what makes the
   next option appear.)
2. Go to Settings > Apps > UpDroid, tap **⋮** (top right) > **Allow restricted settings**,
   and confirm with your fingerprint or PIN.
3. Go back to Accessibility > UpDroid and switch it on.

## Before a Play Store release
Released builds are the **sideload** flavor. A Play release needs more than a build:
- Build the **play** flavor (`./gradlew bundlePlayRelease`). It drops `QUERY_ALL_PACKAGES` and
  `isAccessibilityTool`, which Play restricts, and sees only the System services components it lists.
  Without `isAccessibilityTool`, Android 17 hides the System update page and the Play Store's account
  menu from UpDroid, so there Check All covers the other three rows, and those two only open their screen.
  It asks for consent before anything runs. That screen and "Pixel Only for Now" link to the privacy policy (Play requires
  a link inside the app).
- Sign it with a new upload key (Play App Signing), as an AAB, not an APK.
- Raise `targetSdk` to the level Play requires at the time.
- Test builds (`playDebug`) are `app.updroid.dev`, so they don't clash with the Play install.
- Play's accessibility-service declaration is required, and the privacy policy must cover this version.

## Privacy
The full policy is [docs/privacy.md](docs/privacy.md).
- UpDroid goes online only to ask GitHub for its own new version. (1.3 also downloaded it.) It sends
  nothing about you; GitHub sees your phone's IP address, as with any website. UpDroid 1.2 and
  earlier have no internet permission at all. It has no ads, analytics, or accounts.
- Its accessibility service reads the update pages' buttons and texts only during a Check All run
  you start. Versions after 1.4 skip any box you can type in. Between runs it gets no screen events at all.
- It keeps a short report of the last run (and of the last row tap) on the phone: the UpDroid and Android versions, the phone
  model and language, the steps it took, and the button labels it saw on the update pages (which can
  name apps or components waiting for an update). The report leaves out your Play account's email. It
  leaves the phone only if you long-press the title and share it yourself.
- Its data isn't backed up to the cloud, and uninstalling UpDroid deletes it.

## Help and feedback
Questions, bug reports, and ideas are welcome as [issues](https://github.com/updroid-app/updroid/issues);
[CONTRIBUTING.md](CONTRIBUTING.md) says how. Please report security problems privately, as
[SECURITY.md](SECURITY.md) explains.

## License
UpDroid is under the [MIT license](LICENSE).
