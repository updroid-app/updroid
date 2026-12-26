# Privacy Policy

Effective date: December 25, 2026

**UpDroid collects nothing about you.** No account, no analytics, no ads, and no tracking. We have no server.

This page covers the UpDroid app for Android and its website.

## Going online

**UpDroid 1.2 and earlier** don't have Android's internet permission, so they can't send anything anywhere.

**Versions after 1.2 from GitHub** go online only for their own new version, and send nothing about you:

- When you open UpDroid, once a day, it asks GitHub for the newest version and its release notes. If that fails, it tries again another time you open it.
- **Versions after 1.3**: if you tap **Update**, your browser opens this website, where you can download the new version. UpDroid itself downloads nothing.
- **1.3**: if you tap **Update**, UpDroid downloads the new version from GitHub. Android asks you before it's installed.
- UpDroid doesn't send your phone's model, its Android version, or any ID. GitHub sees your IP address and the time, as with any website, and handles them under [its privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement). We don't see them.

**The Google Play version** never goes online and doesn't have the internet permission. Google Play updates it, and Google adds a small check that your copy came from Google Play.

UpDroid also checks whether you're on Wi-Fi, so system updates download only on an unmetered network.

## The accessibility service

UpDroid uses an accessibility service to press the check and install buttons for you. It:

- In the Google Play version, asks for your consent first, and doesn't run without it.
- Works only when you start it: during Check All, which stops when the run ends, you tap **X**, or you open UpDroid, and when you tap a row that needs a few menu taps to reach its screen. In the Google Play version, tapping a row never uses the service.
- Gets no screen events at all between those.
- Acts only in the update screens it opens: Settings, Google Play, and Google's update and installer apps.
- Reads only those apps' buttons and text, to find the next button to press.
- Never reads what's in other apps (in versions after 1.3) or on your home screen.
- Never reads what you type (in versions after 1.4).
- Never presses restart.

**1.3 and earlier** could also read another app's text if you switched to that app during a run, or had it open beside the update screens. None of it was sent anywhere, but that app's button labels could end up in the report described below. If it was open beside them, UpDroid could also press a button there whose label matched one it was looking for, such as **Update**.

## Installed apps

UpDroid needs to recognize the apps listed on Google's System services page, so it can open the right update. To do this, the version from GitHub can see all the apps on your phone. The Google Play version can look for only about a dozen Google and system apps, such as Chrome. What it finds never leaves your phone.

## On your phone

UpDroid keeps on your phone each row's last version and check time, any newer UpDroid version it found with its release notes, and a short report of the last run and of the last row tap. The report holds the UpDroid and Android versions, the phone model and language, the steps UpDroid took, and the button labels it saw on the update screens, which can name apps waiting for an update. If another app comes to the front during a run, the report can name that app, but not what it shows. It leaves out your Play account's name and email. The Google Play version also keeps your answer to the consent question.

The report leaves your phone only if you share it yourself (long-press the title). UpDroid's data isn't backed up to the cloud or copied to a new phone, and uninstalling UpDroid deletes it.

## The website

The website is hosted on GitHub Pages. GitHub logs visitors' IP addresses to run and secure the service, as described in [GitHub's privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement). We don't see those logs.

The site uses no cookies and no analytics. If you switch between light and dark, the choice is kept only in your browser.

## Downloads

Downloads from GitHub Releases are under GitHub's privacy statement. Downloads from Google Play are under [Google's privacy policy](https://policies.google.com/privacy).

## Questions

Ask in [GitHub Issues](https://github.com/updroid-app/updroid/issues), or email support@gg-apps.com. To report a security problem privately, see [SECURITY.md](https://github.com/updroid-app/updroid/blob/main/SECURITY.md).

## Changes

If UpDroid's handling of data changes, this page changes first, with a new effective date. Every change is listed in the [repository's history](https://github.com/updroid-app/updroid/commits/main/docs/privacy.md).
