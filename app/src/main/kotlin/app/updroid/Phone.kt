package app.updroid

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build

/**
 * Who made this phone, for [Maker]. Every emulator reports Google, so a debug
 * build can pretend to be another maker for CI's "other maker" check:
 * `am start -n app.updroid/.MainActivity --es maker Samsung` (an empty value
 * goes back to the real one). A release build always uses `Build.MANUFACTURER`.
 */
object Phone {

    private const val KEY = "test.maker"

    @Volatile
    private var testMaker: String? = null

    @JvmStatic
    fun maker(): String = testMaker ?: Build.MANUFACTURER

    /** Debug builds only: picks up the pretend maker saved by [setTestMaker]. */
    @JvmStatic
    fun load(context: Context) {
        if (!debuggable(context)) return
        testMaker = context.getSharedPreferences(AutoTapService.PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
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

    private fun debuggable(context: Context): Boolean =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
}
