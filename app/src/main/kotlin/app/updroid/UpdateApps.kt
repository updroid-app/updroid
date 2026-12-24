package app.updroid

/** The apps whose screens UpDroid works in, as plain functions tested on the JVM. */
object UpdateApps {

    /** The only apps a spot may be handed off to: Google's update pages and installers. */
    private val HANDOFF = setOf(
        "com.android.settings", "com.android.vending", "com.google.android.gms",
        "com.google.android.modulemetadata", "com.google.android.packageinstaller",
        "com.android.packageinstaller", "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
    )

    @JvmStatic
    fun mayHandOff(pkg: String?): Boolean = pkg in HANDOFF

    /**
     * UpDroid may read this app's windows: the app the spot's route opens ([expected],
     * null or empty when unknown) or one it may be handed off to. Every other app on
     * screen, such as one the user switched to or the other half of a split screen, is
     * never read.
     */
    @JvmStatic
    fun mayRead(pkg: CharSequence?, expected: String?): Boolean {
        val name = pkg?.toString()
        return !name.isNullOrEmpty() && (name == expected || mayHandOff(name))
    }
}
