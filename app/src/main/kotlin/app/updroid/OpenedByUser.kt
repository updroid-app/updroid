package app.updroid

/**
 * Tells the user opening UpDroid during a run (which stops it) from UpDroid
 * showing by itself, because the page on top of it closed, UpDroid pressed Back,
 * or its screen restarted (a rotation, say). The user comes by way of the home
 * screen or Recents; the others don't.
 */
internal class OpenedByUser {
    private var fromHome = false

    /** UpDroid opened a page: whatever was in front before no longer counts. */
    fun pageOpened() {
        fromHome = false
    }

    /** An app other than UpDroid came to the front; [home] for the home screen or Recents. */
    fun appInFront(home: Boolean) {
        fromHome = home
    }

    /** Asked while UpDroid's own screen is in front. */
    fun stopsRun(running: Boolean): Boolean = running && fromHome
}
