package app.updroid

/**
 * What UpDroid may do depending on who made the phone, as plain functions with
 * no Android calls, so they're tested on the JVM. UpDroid is made for Pixel:
 * the system update labels it knows are Google's, and on another maker's phone
 * the same words can mean something else ("Install now" can restart at once).
 * Callers pass `Build.MANUFACTURER`.
 */
object Maker {

    /** The phone is made by Google (a Pixel, or an emulator with Google's images). */
    @JvmStatic
    fun isGoogle(manufacturer: String?): Boolean =
        manufacturer != null && manufacturer.trim().equals("Google", ignoreCase = true)

    /** UpDroid may press a system update's install button. Never on another maker's phone. */
    @JvmStatic
    fun pressesSystemInstall(manufacturer: String?): Boolean = isGoogle(manufacturer)

    /**
     * A route to one of Google's own update pages (Play services' system update
     * page) may be used. On another maker's phone that page isn't the phone's
     * real update page, so its "up to date" would be a false all-clear.
     */
    @JvmStatic
    fun usesRoute(manufacturer: String?, googleOnly: Boolean): Boolean =
        !googleOnly || isGoogle(manufacturer)

    /**
     * An install button counts as an update waiting. On a page that belongs to
     * the phone's maker, it counts only once UpDroid's own check ran there:
     * Samsung's check itself is a "Download and install" row.
     */
    @JvmStatic
    fun installMeansWaiting(manufacturer: String?, makerPage: Boolean, checkRan: Boolean): Boolean =
        !makerPage || checkRan || isGoogle(manufacturer)

    /**
     * After a check, the check button being usable again counts as "finished,
     * up to date". On a maker's page UpDroid doesn't know the result words, so
     * only its known "up to date" texts may give a green tick there.
     */
    @JvmStatic
    fun trustsButtonResult(manufacturer: String?, makerPage: Boolean): Boolean =
        !makerPage || isGoogle(manufacturer)

    /**
     * The row's "do it by hand" hint may name Pixel's buttons and menus. For the
     * system update rows on another maker's phone, a neutral hint shows instead.
     */
    @JvmStatic
    fun showsPixelHint(manufacturer: String?, systemSpot: Boolean): Boolean =
        !systemSpot || isGoogle(manufacturer)

    /**
     * UpDroid runs on this phone. On a phone not made by Google it shows only
     * "Pixel Only for Now": no rows, no setup, and the service starts no run.
     * The rules above stay for when other makers are supported.
     */
    @JvmStatic
    fun supported(manufacturer: String?): Boolean = isGoogle(manufacturer)
}
