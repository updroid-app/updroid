package app.updroid

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RowsTest {

    private val now = 1_000_000_000_000L
    private val rel: (Long) -> String = { "${(now - it) / 60_000} min. ago" }

    private fun status(r: Rows.Record, version: String? = null) =
        Rows.status(r, version, "Open Settings", now, rel, words)

    // The English strings.xml words.
    private val words = Rows.Words(
        neverChecked = "Never checked", justNow = "Just now", needsYou = "Needs you",
        signInToPlay = "Sign in to Play", updateWaiting = "Update Waiting",
        restartToFinish = "Restart to finish", updateStarted = "Update Started",
        updatingInBackground = "Updating in Background",
    )

    @Test
    fun countsRowsThatNeedYou() {
        assertEquals(0, Rows.needYou(emptyList()))
        assertEquals(2, Rows.needYou(listOf(
            Rows.Record(now, true, null),
            Rows.Record(now, true, "updating"),
            Rows.Record(now, false, "button not found"),
            Rows.Record(now, false, "update available"),
            Rows.Record(now, false, "background"),   // Play is on it
            Rows.Record(0, false, null),             // never checked
        )))
    }

    @Test
    fun neverChecked() {
        assertEquals("Never checked", status(Rows.Record(0, false, null)))
        assertEquals("Android 17 \u2022 Never checked", status(Rows.Record(0, false, null), "Android 17"))
    }

    @Test
    fun okShowsVersionAndTime() {
        assertEquals("Just now", status(Rows.Record(now - 30_000, true, null)))
        assertEquals("Nov 2026 \u2022 5 min. ago", status(Rows.Record(now - 300_000, true, null), "Nov 2026"))
        assertEquals("Update Started \u2022 Just now", status(Rows.Record(now - 1_000, true, "updating")))
        assertEquals("Update Started \u2022 3 min. ago", status(Rows.Record(now - 180_000, true, "updating")))
    }

    @Test
    fun notOkNamesWhatIsLeftAndHidesTheVersion() {
        val t = now - 300_000
        assertEquals("Updating in Background", status(Rows.Record(t, false, "background"), "1.0"))
        assertEquals("Update Waiting \u2022 Restart to finish", status(Rows.Record(t, false, "restart")))
        assertEquals("Update Waiting \u2022 Open Settings", status(Rows.Record(t, false, "update available")))
        assertEquals("Needs you \u2022 Open Settings", status(Rows.Record(t, false, "left the screen"), "1.0"))
        assertEquals("Needs you \u2022 Sign in to Play", status(Rows.Record(t, false, "not signed in")))
    }

    @Test
    fun tickOnlyForARecentGoodCheck() {
        assertTrue(Rows.showsTick(Rows.Record(now - 60_000, true, null), now))
        assertFalse(Rows.showsTick(Rows.Record(now - 8L * 24 * 3_600_000, true, null), now))
        assertFalse(Rows.showsTick(Rows.Record(now - 60_000, false, null), now))
    }

    @Test
    fun warnsWhenTheUserIsNeeded() {
        assertFalse(Rows.warns(Rows.Record(0, false, null)))
        assertFalse(Rows.warns(Rows.Record(now, true, null)))
        assertFalse(Rows.warns(Rows.Record(now, false, "background")))
        assertTrue(Rows.warns(Rows.Record(now, false, "restart")))
    }

    @Test
    fun versions() {
        assertEquals("Nov 2026", Rows.monthYear("2026-11-05", Locale.US))
        assertEquals("Nov 2026", Rows.monthYear("2026-11", Locale.US))
        assertNull(Rows.monthYear("soon", Locale.US))
        assertNull(Rows.monthYear(null, Locale.US))
        assertEquals("Android 17 (Dec 2026)", Rows.systemVersion("17", "2026-12-05", Locale.US))
        assertEquals("Android 17", Rows.systemVersion("17", "", Locale.US))
        assertEquals("48.2.19", Rows.playStoreVersion("48.2.19-31 [0] [PR] 123"))
        assertEquals("55.1.11", Rows.playStoreVersion("55.1.11"))
        assertNull(Rows.playStoreVersion(null))
    }
}
