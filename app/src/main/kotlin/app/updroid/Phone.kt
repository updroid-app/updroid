package app.updroid

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build

/**
 * Who made this phone, for [Maker]. Every emulator reports Google, so a debug
 * build can pretend to be another maker for CI's "other maker" check:
 * `am start -n app.updroid/.MainActivity --es maker Samsung` (an empty value
 * goes back to the real one). A release build always uses `Build.MANUFACTURER`.
 *
 * Every emulator has wallpaper colors too, so a debug build can also hide them
 * from [Palette], to show UpDroid's green: `--ez green true` (false goes back).
 */
object Phone {

    private const val KEY = "test.maker"
    private const val GREEN_KEY = "test.green"

    @Volatile
    private var testMaker: String? = null

    @Volatile
    private var testGreen = false

    @JvmStatic
    fun maker(): String = testMaker ?: Build.MANUFACTURER

    /** True only in a debug build told to show the green colors. */
    fun hidesWallpaperColors(): Boolean = testGreen

    /** Debug builds only: picks up what [setTestMaker] and [setTestGreen] saved. */
    @JvmStatic
    fun load(context: Context) {
        if (!debuggable(context)) return
        val prefs = context.getSharedPreferences(AutoTapService.PREFS, Context.MODE_PRIVATE)
        testMaker = prefs.getString(KEY, null)
        testGreen = prefs.getBoolean(GREEN_KEY, false)
    }

    /** Debug builds only: saves a pretend maker, or clears it when [maker] is empty. */
    @JvmStatic
    fun setTestMaker(context: Context, maker: String?) {
        if (!debuggable(context)) return
        val value = maker?.trim()?.takeIf { it.isNotEmpty() }
        val edit = context.getSharedPreferences(AutoTapService.PREFS, Context.MODE_PRIVATE).edit()
        if (value == null) edit.remove(KEY) else edit.putString(KEY, value)
        edit.apply()
        testMaker = value
    }

    /** Debug builds only: hides the wallpaper colors, or brings them back. */
    fun setTestGreen(context: Context, green: Boolean) {
        if (!debuggable(context)) return
        context.getSharedPreferences(AutoTapService.PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(GREEN_KEY, green).apply()
        testGreen = green
    }

    private fun debuggable(context: Context): Boolean =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
}
