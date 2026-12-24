# UpDroid: notes for Claude

UpDroid is an Android app for Pixel phones. It gathers every update spot in one place and, with Check All, presses the check and install buttons using an accessibility service. Personal context (the owner's devices, local paths, test history) is in the git-ignored `CLAUDE.local.md`; read it too. Verify anything that may have changed before relying on it.

## The app

- Java for the service and its logic (`AutoTapService`, `Spots`, `Text`); Kotlin for all UI and new plain logic (AGP 9 built-in Kotlin, raised to 2.4.21 by the `kotlin-gradle-plugin` classpath line in the top-level `build.gradle`; no Kotlin plugin line), package `app.updroid`. AndroidX is on. All UI is Jetpack Compose with Material 3, with no Views or XML layouts left: the Compose compiler plugin (`org.jetbrains.kotlin.plugin.compose`) must carry the same version as that Kotlin (Dependabot groups the two so they move together), and the Compose BOM (2026.12.00: Compose 1.13.1, Material 3 1.5.0) pins the libraries, with `activity-compose`. R8 shrinks the release build. AGP 9.5.3 (Gradle 9.9.4), compileSdk 37.1 (API 37 minor release 1, which Compose 1.13 needs), targetSdk 37, minSdk 33 (Android 13, where restricted settings and the back callback start). versionCode/versionName live in `app/build.gradle` (0.52 = code 52; from 1.0 on, 1.x = code 100 + x, so 1.0 = 100 installs over 0.52 and 0.53). Bump both for every release. All text UpDroid shows is in `res/values/strings.xml`: the two screens, the progress card, spot titles and hints (`Spot.titleRes`/`hintRes`) and the row status words (`Rows.Words`, filled from resources so `Rows.kt` stays Android-free). The run report stays English on purpose: CI parses it and it is shared for debugging; `Spot.title` is its English name.
- There are five spots: System Update, Google Play System Update, Google System Services, Play Store (self-update) and App Updates.
- `Spots.java` holds the routes (intents, then navigation taps) and the button labels in English and Spanish.
- `AutoTapService.java` is the accessibility service. It polls the screen, follows each spot's taps, presses check, waits until "Checking…" is gone (90 s at most), then presses install or Update buttons. It never presses restart. System updates install only on an unmetered network (usually Wi-Fi). It presses only in the app the spot opened (or a Google update app or installer its own press brought up within 15 s); a spot's first screen must be its route's app or one of those; a Play sign-in page ends Play spots as "Sign in to Play" without pressing; it never reads the home screen or the taskbar; if another app comes to the front, it waits 4 s, then the spot ends as "Needs you". A check with no result after 90 s also ends as "Needs you".
  - System Services: components listed under "Available updates" are read by screen position, scrolled up to 3 times, mapped to packages (system apps plus a known list: WebView, Chrome, Trichrome, Play services, Android System Key Verifier = com.google.android.contactkeys), and capped at 5. Each one opens `market://details?id=pkg`, then UpDroid presses Update.
  - Play redirects those links to SystemServicesActivity and reuses a live instance, so UpDroid first presses Back until the services list (or the previous component's page) is gone. A details page counts as loaded only when the list is gone, a details button shows and the component's name shows. Components without a Play page are shown as "Updating in Background".
  - Play Store self-update has no direct link, so UpDroid goes profile > Settings > About > Update Play Store. App Updates uses VIEW_MY_DOWNLOADS, then Manage apps > "All apps up to date" > Downloads.
- `MainActivity.kt` (a ComponentActivity, one Compose root) shows rows as "version • relative time", plus Check All, or in their place the 3-step setup (try accessibility once, then App Info ⋮ > Allow restricted settings, then accessibility again) while `showingSetup` is set. `render()` bumps a state counter to redraw the rows, every second during a run. An OnBackPressedCallback, enabled only on setup, takes Back to the main screen. Row taps are ignored while Check All runs. Long-press the title to share the run report and the last row-tap report (the title is not a D-pad focus stop, so CI's key presses reach Check All).
- Row taps are shortcuts only. They open the update screen, navigating only where there's no direct link, and never press check or change a row's status. Check All is the only thing that presses buttons.
- UpDroid must install what it finds, not just report it, and must let every check finish before moving on.
- `Text.java` holds the label matching (clean, exact, prefix, partial); `app/src/test` has its JVM tests, run in CI.
- `Rows.kt` (`app/src/main/kotlin`) holds what each row says (status line, tick, warning color, versions) as plain functions; `app/src/test/kotlin` tests it. MainActivity only reads prefs and draws.
- `Maker.kt` holds what depends on who made the phone, as plain functions tested in `MakerTest`: system install buttons are pressed only on Google-made phones; elsewhere Google's own system update page (Play services) is never opened, an install label on the maker's own System Update page counts as "Update Waiting" only after UpDroid pressed the check itself (Samsung's check is a "Download and install" row), a check button alone gives no green tick there, the system rows show a neutral hint. Those rules are kept for later, but for now `Maker.supported` is false on any phone not made by Google: the main screen shows only "Pixel Only for Now" (no rows, no setup) and `AutoTapService.startRun`/`startOne` refuse to start. Every check reads the maker through `Phone.maker()`, which is `Build.MANUFACTURER` except that a debug build can pretend to be another maker (`--es maker Samsung` to MainActivity; empty clears it) for CI. None of this has run on a real non-Google phone.
- The service gets screen events only during a run; outside one its event types are switched off.
- `Palette.kt` holds the colors of the screens and the progress card: the phone's wallpaper colors (Material You) where it has them, UpDroid's green where it doesn't. It tells them apart by comparing a system color with `Resources.getSystem()`, which wallpaper colors don't change. In the dark theme the button is a mid tone with white text, not Material's pastel (the owner found that too light); the green tick and red warning never change. The launcher icon is always green, except as a themed icon.
- `Overlay.kt` draws a progress card with X and a frame, as ComposeViews in accessibility-overlay windows the service adds. A service has no activity, so the overlay gives them its own lifecycle and saved-state owner (resumed until `hide()`). The frame has FLAG_KEEP_SCREEN_ON; `covers(x, y)` keeps the service from pressing under the card.
- `app/src/main/assets/adi-registration.properties` holds the one-line code Google gave to register `app.updroid` under Android developer verification (proof that the UpDroid key is ours). Google registered the package and verified the key on 2026-12-21, from the 1.1 APK. The code is not a secret; keep it in every build.
- Flavors: `sideload` is what releases ship. It has QUERY_ALL_PACKAGES and isAccessibilityTool=true. `play` (`app/src/play/`) drops both and uses `<queries>`. It is built in CI but has never been tested on a device.
- Scope is Pixel only for now. Other brands come later through per-maker profiles, Samsung first.

## Build and CI

- `.github/workflows/build.yml` runs for pull requests, pushes to main, `v*` tags and manual runs. Actions minutes are limited (2,000 a month on the free plan), so the emulator jobs run only for pull requests, tags and manual runs; a push to main runs `build` alone, and a newer push cancels an older run of the same branch. The `build` job builds `sideload` release (unsigned) and `play` debug, runs the unit tests and lint, and uploads the unsigned APK; the `sign` job signs it (see signing below), checks the signature and uploads it as the `UpDroid-apk` artifact. The `emulator` job runs Check All on four emulators (phone on Android 15; Android 13 with large text; Pixel Tablet; Android 17, the target SDK) with the debug build, which R8 does not touch; a fifth, `other-maker`, has the debug build pretend to be a Samsung phone and fails unless the screen says "Pixel Only for Now", shows no Check All, and the debug autorun starts no run; `emulator (release APK)` installs the signed, shrunk APK from `sign`, starts the run from the Check All button with key presses and reads the report from the log. Each fails on an ERROR line, an UpDroid crash, an emulator that restarted its Android (4 GB RAM each), an unfinished run or an unfinished System Update check; its results are the `emulator-out-<name>` artifacts. The emulators have no Google account, so they prove the app runs, not the Play spots: only System Update completes there, and Play shows its sign-in page ("Needs you • Sign in to Play"). Android 13 has only run on such an emulator and Android 14 not at all; the Play spots are proven on a real Pixel on Android 17 only. Each run log starts with the version, version code and commit. The `publish` job runs only for a pushed `v*` tag on main, after both pass, and is the only job with write access. Before publishing, it attests the APK's build provenance (`gh attestation verify <apk> --repo updroid-app/updroid`); PR runs skip this job, so only a real release tests a change to it.
- Every action is pinned to a commit SHA, with its version in a comment on the same `uses:` line so Dependabot keeps both current; checkouts don't keep the token. `build` first runs `gradle/actions/wrapper-validation` on `gradle-wrapper.jar`, and `gradle-wrapper.properties` pins the Gradle zip's `distributionSha256Sum` (from services.gradle.org); update it with every Gradle bump.
- Signing uses the secrets UPDROID_KEYSTORE_B64, UPDROID_KEYSTORE_PASSWORD and the optional UPDROID_KEY_PASSWORD (key alias `updroid`). Only pushed `v*` tags get them (`REAL_KEY` in `sign`), and missing secrets fail those runs. Pull requests (from forks and Dependabot too), pushes to main and manual runs never see them: they are signed with a throwaway key made for that run, so the emulator jobs still install the APK, and skip the certificate check. Gradle never runs where the key is: `build` makes the release APK unsigned with no secrets, and the `sign` job, on a fresh runner that never checks out the project, runs only the SDK's `zipalign` and `apksigner`. A tag is always held to the pinned certificate, and `publish` checks it again before releasing. `scripts/archive-release.ps1` archives published releases only. Never commit a key, a password or a keystore.
- Dependabot (`.github/dependabot.yml`) opens one grouped pull request a week for Gradle and one for GitHub Actions, with no commit prefix. Kotlin (`kotlin-gradle-plugin`) and the Compose compiler plugin (`org.jetbrains.kotlin.plugin.compose`) must match, so they form their own `kotlin` group and always move together.
- `LICENSE` (MIT, "ggolcher"), `SECURITY.md` (private vulnerability reporting), `CONTRIBUTING.md` (issue first) and the issue forms in `.github/ISSUE_TEMPLATE/` (bug, idea, question; blank issues off) match the owner's other apps, with only the app's details changed.

## Releases

1. Move the "## Unreleased" lines in `CHANGELOG.md` under "## x.y (yyyy-mm-dd)" and bump versionCode/versionName to match.
2. Commit "UpDroid x.y" on main and wait for its Build APK run to pass, then run `pwsh scripts/release.ps1`. It checks the version, the changelog and that run, pushes the tag `vx.y`, and the tag's build publishes the GitHub release `vx.y` (UpDroid-x.y.apk and SHA256SUMS; notes = that changelog section) and refreshes the `latest` release (UpDroid.apk, the phone download link).
3. The script then runs `scripts/archive-release.ps1 vx.y`, which downloads the published APK and copies it, SHA256SUMS and a source zip to the folder in the git-ignored `.release-folder`.

Pushes to main without a tag run only the `build` job and publish nothing.

## Git

- Commit through git only, never through GitHub's website or API (those carry a different author). The repo-local author is the owner's GitHub noreply address.
- Work on a branch in a worktree under `.claude/worktrees/`; never stash, reset or switch branches in the shared checkout.
- Features and fixes go through a PR so CI runs: a branch push without a PR runs nothing. Release commits go straight to main.
- Merge by fast-forwarding main to the branch (`git push origin origin/<branch>:refs/heads/main`, rebasing first if needed). Never the merge button.
- Every merge, push to main, release, and anything public or paid needs the owner's OK.
- Subjects are short plain English saying what changed for the user; no conventional-commit prefixes. Update README.md and the CHANGELOG "Unreleased" section in the same commit as the change.

## Audits

- One long-lived Auditor session on a different model reviews work when the owner asks, once a piece of work is done.
- The brief names the branch or commits and the scope, gives the code but not the conclusions, and says: adversarially verify, change nothing.
- The auditor writes its report as `audit-<topic>.md` in the audits folder named in `CLAUDE.local.md`. A repeat review of the same work is `audit-<topic>-round2.md`, then round3, and so on. Fixes are confirmed in a new round file, never by editing an old report.
- Report format, shared with the owner's other apps:
  - Title "# Audit: <what>", naming the branch or PR and the head commit.
  - One line giving the date and scope, saying the review was read-only, and naming the CI runs read.
  - "## Verdict" first, in one or two sentences: whether anything blocks merging, releasing or testing.
  - Findings grouped by area and numbered within each section. Each says what's wrong, gives a concrete failure case and suggests a fix. Small items start with "Nit:".
  - No severity ratings, global IDs or status column.
  - It ends with a "Checked and fine" list and a "Not verified" list. Anything that depends on the phone's live UI is not verified until a device run shows it.
- `AUDIT-LEDGER.md` in the audits folder is the frozen record of the first 17 rounds (to 0.50). Read it for past findings, but don't update it.
- Findings go to the owner before fixing. Fixes land in one commit.

## Copy

- Minimal Pixel-style UI, very few words, Title Case for titles and buttons.
- US English, no em dashes, Oxford comma.

## Open to-dos

1. Verify a real System Update install when Google ships the next one. It can't be rolled back.
2. Play Store release (see the README checklist): new upload key, AAB, ".dev" suffix for test builds, test the `play` flavor, the policy review for an accessibility app, a privacy page, and ideally submission from the release tag through the Play Developer API.
3. Left from the 0.50 audit (`audit-full-0.50.md`):
   - Before any non-Pixel profile, make install labels per-maker (Samsung's "Install now" restarts at once). Until then system install buttons are pressed only on Google-made phones.
