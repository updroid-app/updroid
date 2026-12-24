package app.updroid

/** What [Updater] makes of GitHub's answer, as plain functions with no Android calls, so they're tested on the JVM. */
internal object Releases {

    private const val DAY = 24 * 60 * 60 * 1000L
    private const val MAX_NOTES = 40
    private const val MAX_NOTE_LENGTH = 600

    private val TAG = Regex("v(\\d{1,4}\\.\\d{1,4})")
    private val VERSION = Regex("(\\d{1,4})\\.(\\d{1,4})")
    private val BULLET = Regex("^\\s*[-*]\\s+")
    private val LINK = Regex("\\[([^\\]]*)]\\([^)]*\\)")

    /** "v1.3" is version "1.3"; anything else isn't a version. */
    fun version(tag: String): String? = TAG.matchEntire(tag)?.groupValues?.get(1)

    /** Compares the numbers, so 1.10 is newer than 1.9. False when either one isn't a version. */
    fun isNewer(version: String, current: String): Boolean {
        val (major, minor) = numbers(version) ?: return false
        val (currentMajor, currentMinor) = numbers(current) ?: return false
        return if (major != currentMajor) major > currentMajor else minor > currentMinor
    }

    private fun numbers(version: String): Pair<Int, Int>? =
        VERSION.matchEntire(version)?.destructured?.let { (major, minor) -> major.toInt() to minor.toInt() }

    /** At most once a day. A time in the future means the phone's clock was changed: check again. */
    fun isDue(lastCheck: Long, now: Long): Boolean = lastCheck > now || now - lastCheck >= DAY

    /**
     * The release notes as plain text, one string per point. A link keeps only its
     * words, so nothing in the notes can be opened.
     */
    fun notes(body: String): List<String> {
        val points = mutableListOf<StringBuilder>()
        var joins = false // the next plain line goes on with this point
        for (raw in body.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) {
                joins = false
                continue
            }
            val bullet = BULLET.containsMatchIn(raw)
            val text = plain(if (bullet) raw.replaceFirst(BULLET, "") else line)
            if (text.isEmpty()) continue
            if (!bullet && joins) points.last().append(' ').append(text) else points.add(StringBuilder(text))
            joins = true
        }
        return points.take(MAX_NOTES).map { point ->
            point.toString().let { if (it.length <= MAX_NOTE_LENGTH) it else it.take(MAX_NOTE_LENGTH).trimEnd() + "…" }
        }
    }

    private fun plain(text: String): String = text
        .replace(LINK, "$1")
        .replace("**", "")
        .replace("`", "")
        .trimStart('#')
        .filterNot { it.isISOControl() }
        .trim()

    /** The only places a download may come from: GitHub, and where GitHub keeps release files. */
    fun mayDownloadFrom(protocol: String, host: String): Boolean =
        protocol == "https" && (host == "github.com" || host.endsWith(".githubusercontent.com"))
}
