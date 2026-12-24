package app.updroid

/**
 * What differs between the GitHub version and the Google Play version, as plain
 * functions with no Android calls, so they're tested on the JVM. Callers pass
 * `BuildConfig.PLAY`.
 *
 * Play doesn't let UpDroid call itself an accessibility tool, and without that Android
 * hides the System Update page and Play's account menu from it (seen on Android 17).
 * So there Check All leaves those two rows to the user, and nothing runs until the
 * user has agreed on the consent screen, which Play requires.
 */
object Edition {

    private val LEFT_TO_USER = setOf("system", "playstore")

    /** Check All checks this spot itself; the others only open their screen. */
    @JvmStatic
    fun checks(play: Boolean, spotId: String): Boolean = !play || spotId !in LEFT_TO_USER

    /**
     * A System services component UpDroid can't match to an app needs the user. The
     * GitHub version sees every app, so there Play is updating it in the background;
     * the Play version sees only the components its manifest lists.
     */
    @JvmStatic
    fun unmatchedNeedsUser(play: Boolean): Boolean = play

    /** Check All may run. [agreed] is the user's answer on the consent screen, null before any. */
    @JvmStatic
    fun mayRun(play: Boolean, agreed: Boolean?): Boolean = !play || agreed == true

    /** The consent screen shows by itself only until it's answered. */
    @JvmStatic
    fun asksAtStart(play: Boolean, agreed: Boolean?): Boolean = play && agreed == null

    /**
     * A row tap may use the service to tap through menus. Not in the Play version: its
     * consent screen says the service works only after Check All is tapped.
     */
    @JvmStatic
    fun rowsUseService(play: Boolean): Boolean = !play
}
