# Security

## Reporting a problem

If you find a security problem in UpDroid, please report it privately: open the repository's **Security** tab and choose **Report a vulnerability**. Please don't open a public issue for it.

Include what you found, how to reproduce it, and which version of UpDroid, which phone, and which Android version you used. You'll get an answer as soon as possible; a fix ships in the next release, and the release notes say what was fixed.

## What counts

UpDroid is an Android app that opens a Pixel's update pages and presses their check and install buttons with an accessibility service. These would be security problems:

- UpDroid presses anything outside the update pages it opened (or the Google update apps and installers they hand off to), or presses anything when no Check All run is going.
- UpDroid presses a restart button.
- Text on a screen makes UpDroid run code, crash in a way someone could cause on purpose, or press something other than a check, install, or update button.
- UpDroid goes online for anything but its own new versions, sends anything about you or your phone, or keeps more on the phone than its short run report.
- An APK on the releases page isn't signed with UpDroid's key, or doesn't match its checksum file.

## Supported versions

Only the latest release gets fixes. Updating to it is the way to get them.

## Checking a download

There are two ways to check on a computer that a download is the file the release workflow built. The examples use 1.6; put in the version you downloaded. The `UpDroid.apk` on the website is the same file as the newest release's `UpDroid-x.y.apk`, under another name.

**Checksum.** Each release lists its APK's SHA-256 checksum in `SHA256SUMS.txt` (named `SHA256SUMS` up to 1.6). Compute your download's checksum and compare the two:

- Windows (PowerShell): `Get-FileHash UpDroid-1.6.apk`
- Mac (Terminal): `shasum -a 256 UpDroid-1.6.apk`

**Build provenance.** Starting with 1.2, each release's APK also has a signed record from GitHub that it was built by this repository's release workflow from the release's tag. With the [GitHub CLI](https://cli.github.com/) installed, check a file with:

```bash
gh attestation verify UpDroid-1.6.apk --repo updroid-app/updroid
```

## How UpDroid limits the damage

- Up to 1.2, UpDroid has no internet permission. After 1.2, it goes online only to ask GitHub for its own new version, at a fixed address, and it sends nothing about you or your phone. The accessibility service never uses that code.
- It has no permission to install apps: its Update button opens updroid.app, always the same address. From GitHub's answer it uses only the version number and the notes, as plain text.
- 1.3 alone also downloaded and installed its own new version: only if it was UpDroid, newer, and signed with the same key, and only after you confirmed in Android's own prompt.
- Its accessibility service gets screen events only during a Check All run you start. Between runs they're switched off.
- During a run it presses only in the app an update page opened, never on the home screen or the taskbar, and never a restart button. If another app comes to the front, it stops pressing and leaves that row to you.
- The run report stays on the phone, leaves out your Play account's email, and leaves it only if you share it yourself. UpDroid's data isn't backed up to the cloud.
- Every release is signed with the same key, checked against that key's certificate before it's published, and comes with a checksum file.
