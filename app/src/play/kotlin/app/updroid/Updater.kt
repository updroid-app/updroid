package app.updroid

import android.content.Context

/** The Play version never updates itself: Google Play does. The real one is in `src/sideload`. */
internal object Updater {
    val found: NewVersion? = null
    val step = UpdateStep.READY
    val progress: Float? = null

    fun onResume(c: Context) = Unit
    fun onPause() = Unit
    fun update(c: Context) = Unit
    fun openSettings(c: Context) = Unit
    fun stop(c: Context) = Unit
    fun pretend(c: Context, version: String?) = Unit
}
