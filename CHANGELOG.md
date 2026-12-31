# Changelog

What's new in each version of UpDroid. The section for a version becomes its release notes on GitHub. 1.0 is the first public release; 0.50 to 0.52 were never public and are listed for reference. 1.5 was never released: its change is part of 1.6.

## Unreleased

- The checksum file on each release is now named `SHA256SUMS.txt`.

## 1.6 (2026-12-25)

- On phones not made by Google, the "Pixel Only for Now" screen now links to the Privacy Policy.
- During Check All, UpDroid now skips any box you can type in, instead of reading what's in it.

## 1.4 (2026-12-24)

- For a newer UpDroid, Update now opens [updroid.app](https://updroid.app), where you download it. UpDroid no longer downloads or installs its own updates, and no longer asks for the permission to install apps. If you're on 1.3, Update still installs this version for you, one last time.
- Google Play Protect blocked 1.3 as harmful. In our tests, being able to both go online and install apps caused it.
- During Check All, UpDroid now reads only its update apps: Settings, Google Play, and Google's update and installer apps. Before, it could also read an app you switched to or had open in split screen, save its button labels in the run report, and, in split screen, press a button there with a matching label. Nothing left your phone unless you shared that report.

## 1.3 (2026-12-24)

- UpDroid has a website, [updroid.app](https://updroid.app), with a user guide, the privacy policy, and support.
- UpDroid tells you when a newer version of itself is out, and can install it. When you open it, once a day, it asks GitHub for its newest version. If there is one, a line under Check All (or under "Pixel Only for Now") opens its release notes, with an Update button. This is the only thing UpDroid goes online for, and it sends nothing about you. For this, it now asks for the internet permission and the permission to install apps. From 1.2, install this version yourself. After that, UpDroid can update itself, and Android asks you once to allow it.
- UpDroid is easier to use with TalkBack, a keyboard, or large touch targets:
  - Opening UpDroid from the home screen or Recents during Check All stops the run. Before, only the X on the progress card stopped it right away, and TalkBack's swipes and a keyboard can't reach that X. On the home screen, UpDroid now waits 30 seconds before it opens the next page, so there's time to do that.
  - TalkBack says each step of Check All, such as "2 of 5, Google Play System Update", and how the run ended.
  - TalkBack says when a row has a green tick, reads each setup step as one item, and can jump to the screens' titles.
  - The row you're on has a clear outline when you move with a keyboard.
  - The X on the progress card is easier to hit.
  - The Play Store check works with TalkBack on. Before, it ended as "Needs you".

## 1.2 (2026-12-23)

- UpDroid now follows your phone's wallpaper colors (Material You): the background, the buttons, the row icons, and the frame and progress card shown during Check All. On a phone without wallpaper colors, they are green.
- The icon is green (it was purple).
- On a phone from another maker, the "Pixel Only for Now" screen shows UpDroid's icon, with the text centered under it.
- When a row's text wraps onto more lines, its icon stays beside the title instead of moving down.
- Each release now carries signed proof that GitHub built its APK from the public code. The README says how to check it.

## 1.1 (2026-12-21)

- UpDroid carries the code Google asks for to register it under Android developer verification, so it can install as an app from a verified developer.
- Built with Kotlin 2.4.21 (was 2.2.10). Nothing changes on screen.

## 1.0 (2026-12-20)

- UpDroid is Pixel only for now. On a phone from another maker it shows "Pixel Only for Now" and runs nothing.
- UpDroid is open source under the MIT license. The README says what UpDroid reads and keeps (Privacy), and how to ask a question, report a bug, or suggest an idea (Help and feedback).
- Only releases are signed with UpDroid's key. Pull requests and other test builds are signed with a throwaway key, and Gradle and its plugins never run where the real one is.
- UpDroid's screens, the setup steps, and the progress card shown during Check All are rebuilt with Jetpack Compose, Google's current way to make Android screens. They look nearly the same and work the same.

## 0.52 (2026-12-18)

- If another app flashes up while a page is opening and then goes away, the check carries on instead of giving up.
- All of UpDroid's own text is ready for translation.
- Each check waits for the right page to open: if another app pops up first (a call, say), UpDroid never presses in that app, and the row says "Needs you" if the page doesn't show.
- A hand-off between Google's update pages (Settings to Play services, say) may now take up to 15 seconds instead of 5 before the check gives up.
- If the Play Store isn't signed in to a Google account, UpDroid doesn't press anything on its sign-in page, and the row says "Sign in to Play".

## 0.51 (2026-12-18)

- A system update that's already offered is installed on every run, not only the first.
- A check that never shows a result now says "Needs you" instead of getting a green tick.
- A screen that changes while it's being read no longer stops the run.
- UpDroid presses only in the app it opened: if you switch apps during a run, it stops pressing and leaves that row to you.
- Pressing "Update all" counts as started right away, without a long wait.
- A page that's already downloading or installing an update says "Update Started".
- When a restart is all that's left, the row says so.
- Row taps are ignored while Check All runs.
- The run report leaves out your Play account's email, and lists no on-screen labels while account details are showing.
- The app's data isn't backed up to the cloud.
- Releases come with a SHA256SUMS file, and are published only from main after the emulator test passes.
- UpDroid asks for screen events only during a run, and it no longer asks for view IDs.
- The Back gesture on the setup screen returns to the main screen again on Android 16 and up.
- On phones not made by Google, UpDroid finds system updates but leaves installing them to you.
- Play Store opens straight from its launcher, skipping a route that never works.
- TalkBack announces Check All, the rows, and the setup buttons as buttons, and the setup back arrow as "Back".
- Right after an update or restart, the main screen switches to Check All as soon as auto-tap connects, without reopening the app.
- Built for Android 17 (target SDK 37) with the current Android build tools. UpDroid now needs Android 13 or later.
- On a tablet, an unfolded phone or in landscape, the main screen stays centered instead of stretching edge to edge.
- The progress card shows up to two lines, so long statuses fit at large text sizes.
- UpDroid never presses icons on the home screen or the taskbar.
- After UpDroid opens a page, only Google's update apps and installers can take over from it, and a hand-off is timed from when the page appeared.
- The run report starts with the exact build it came from.
- The release APK is shrunk and optimized.

## 0.50 (2026-12-18)

- Check All goes through the whole System services list, stops if it can't tell where it is, and matches install buttons by their exact label.
- A component whose Update was just pressed isn't opened again.
- The screen stays on during a run.
- Play Store self-updates and app updates count as started once Update is pressed.
