package app.updroid

import android.content.Context

/** The Play version never looks for new versions: Google Play updates it. The real one is in `src/sideload`. */
internal object Updater {
    val found: NewVersion? = null

    fun onResume(c: Context) = Unit
    fun openSite(c: Context) = Unit
    fun pretend(c: Context, version: String?) = Unit
}
