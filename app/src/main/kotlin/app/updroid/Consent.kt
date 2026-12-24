package app.updroid

import android.content.Context

/** The answer given on the Play version's consent screen, kept on the phone. */
internal object Consent {
    private const val KEY = "consent"

    private fun prefs(c: Context) = c.getSharedPreferences(AutoTapService.PREFS, Context.MODE_PRIVATE)

    /** True for Agree, false for Not Now, null when it hasn't been answered. */
    @JvmStatic
    fun answer(c: Context): Boolean? =
        prefs(c).run { if (contains(KEY)) getBoolean(KEY, false) else null }

    fun save(c: Context, agreed: Boolean) = prefs(c).edit().putBoolean(KEY, agreed).apply()
}
