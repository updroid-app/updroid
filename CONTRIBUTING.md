# Contributing to UpDroid

Thanks for helping. Bug reports and ideas are welcome as issues, and GitHub Issues is also where to ask for help. Pull requests are welcome too, once we've agreed in an issue that the change fits, so nobody spends time on something that won't be merged.

## Reporting a bug

Open an issue and include:

- The UpDroid version (Settings > Apps > UpDroid, at the bottom), your phone model, and your Android version (Settings > About phone).
- Your phone's language. UpDroid understands update pages in English and Spanish.
- Which row went wrong, what you did, what you expected, and what happened instead.
- If you can, the run report: long-press the UpDroid title and share it. Read it before you paste it, since issues are public. It lists the labels UpDroid saw on the update pages.

Security problems are the exception: report them privately, as [SECURITY.md](SECURITY.md) explains.

## Suggesting an idea

Open an issue that describes the problem you ran into, not just the feature you'd like. That makes it easier to find the simplest fix.

UpDroid is deliberately small: one screen with your update spots and one button that checks them all. Ideas that add many options or settings may be turned down for that reason. For now it supports Pixel phones only; other brands may come later.

## Sending a pull request

Once an issue says the change is welcome:

1. Fork the repository and make your change on a branch.
2. Build and run it with Android Studio (see [Getting it on your phone](README.md#getting-it-on-your-phone)), and run the unit tests with `./gradlew testSideloadDebugUnitTest`. Every pull request is also built and run on emulators by GitHub Actions, signed with a test key.
3. Update the [README](README.md) when behavior changes, and add a line to [CHANGELOG.md](CHANGELOG.md) under "Unreleased" (create the section if there isn't one).
4. Keep it focused: one fix or feature per pull request, and link the issue.

A few conventions:

- **Code**: Java for the accessibility service and its logic, Kotlin and Jetpack Compose for the screens and new code. Android 13 or later. Please ask in the issue before adding a library.
- **Safety**: UpDroid presses buttons only during a Check All run, only in the app it opened, and never a restart button. A change must keep all three.
- **Wording in the app**: short and plain, Title Case for titles and buttons, no em dashes. All text goes in `res/values/strings.xml`.
- **Privacy**: commits and files must not contain personal details, such as your local paths, user name, employer, or email (use your GitHub noreply address for commits). The same goes for screenshots and run reports.

## License

UpDroid is under the [MIT license](LICENSE). By sending a pull request, you agree that your contribution is released under the same license.
