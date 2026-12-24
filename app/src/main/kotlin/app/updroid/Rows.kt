package app.updroid

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * What each main-screen row says, as plain functions with no Android calls, so
 * they're tested on the JVM and can back a Compose screen later unchanged.
 */
object Rows {

    private const val MINUTE = 60_000L
    private const val WEEK = 7 * 24 * 60 * MINUTE

    /** One spot's last result, as the service saved it. */
    data class Record(val time: Long, val ok: Boolean, val why: String?)

    /** The words a status line is made of, from the app's string resources. */
    data class Words(
        val neverChecked: String,
        val justNow: String,
        val needsYou: String,
        val signInToPlay: String,
        val updateWaiting: String,
        val restartToFinish: String,
        val updateStarted: String,
        val updatingInBackground: String,
    )

    /**
     * The row's second line, such as "Android 17 (Nov 2026) • 5 min. ago".
     * [relative] formats a past time ("5 min. ago"); [version] may be null.
     */
    @JvmStatic
    fun status(r: Record, version: String?, manualHint: String, now: Long,
               relative: (Long) -> String, w: Words): String {
        val checked = when {
            r.time == 0L -> w.neverChecked
            !r.ok -> return when (r.why) {
                "background" -> w.updatingInBackground
                "restart" -> "${w.updateWaiting} \u2022 ${w.restartToFinish}"
                "update available" -> "${w.updateWaiting} \u2022 $manualHint"
                "not signed in" -> "${w.needsYou} \u2022 ${w.signInToPlay}"
                else -> "${w.needsYou} \u2022 $manualHint"
            }
            r.why == "updating" -> "${w.updateStarted} \u2022 " + ago(r.time, now, relative, w)
            else -> ago(r.time, now, relative, w)
        }
        return if (version == null) checked else "$version \u2022 $checked"
    }

    private fun ago(time: Long, now: Long, relative: (Long) -> String, w: Words) =
        if (now - time < MINUTE) w.justNow else relative(time)

    /** The row shows a green tick: its last check went fine within a week. */
    @JvmStatic
    fun showsTick(r: Record, now: Long): Boolean = r.ok && now - r.time < WEEK

    /** The status line is drawn in the warning color: the row needs the user. */
    @JvmStatic
    fun warns(r: Record): Boolean = r.time != 0L && !r.ok && r.why != "background"

    /** How many rows need the user, for what TalkBack says when Check All ends. */
    @JvmStatic
    fun needYou(records: List<Record>): Int = records.count { warns(it) }

    /** "Android 17 (Nov 2026)", or without the patch month when it's unknown. */
    @JvmStatic
    fun systemVersion(release: String, securityPatch: String?, locale: Locale): String {
        val patch = monthYear(securityPatch, locale)
        return "Android $release" + if (patch != null) " ($patch)" else ""
    }

    /** "48.2.19-31 [0] [PR] 123" -> "48.2.19" */
    @JvmStatic
    fun playStoreVersion(versionName: String?): String? {
        if (versionName == null) return null
        val dash = versionName.indexOf('-')
        return if (dash > 0) versionName.substring(0, dash) else versionName
    }

    /** "2026-11-05" or "2026-11" -> "Nov 2026"; null when it isn't a date. */
    @JvmStatic
    fun monthYear(ymd: String?, locale: Locale): String? {
        if (ymd == null) return null
        for (f in arrayOf("yyyy-MM-dd", "yyyy-MM")) {
            try {
                val p = SimpleDateFormat(f, Locale.US).apply { isLenient = false }
                val d = p.parse(ymd) ?: continue
                return SimpleDateFormat("MMM yyyy", locale).format(d)
            } catch (e: ParseException) {
            }
        }
        return null
    }
}
