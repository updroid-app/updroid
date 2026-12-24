package app.updroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {
    private val day = 24 * 60 * 60 * 1000L

    @Test fun readsTheVersionFromTheTag() {
        assertEquals("1.3", Releases.version("v1.3"))
        assertEquals("1.10", Releases.version("v1.10"))
    }

    @Test fun refusesOtherTags() {
        for (tag in listOf("latest", "1.3", "v1", "v1.3.1", "v1.3-beta", "v1.3\n", " v1.3", "v99999.1", ""))
            assertNull(tag, Releases.version(tag))
    }

    @Test fun comparesNumbersNotLetters() {
        assertTrue(Releases.isNewer("1.3", "1.2"))
        assertTrue(Releases.isNewer("1.10", "1.9"))
        assertTrue(Releases.isNewer("2.0", "1.12"))
        assertFalse(Releases.isNewer("1.2", "1.2"))
        assertFalse(Releases.isNewer("1.2", "1.3"))
        assertFalse(Releases.isNewer("1.9", "2.0"))
    }

    @Test fun somethingThatIsntAVersionIsNeverNewer() {
        assertFalse(Releases.isNewer("latest", "1.2"))
        assertFalse(Releases.isNewer("9.9", "local"))
    }

    @Test fun checksOnceADay() {
        val now = 100 * day
        assertTrue(Releases.isDue(0, now))
        assertFalse(Releases.isDue(now - day + 1, now))
        assertTrue(Releases.isDue(now - day, now))
    }

    @Test fun checksAgainWhenTheClockWentBack() = assertTrue(Releases.isDue(101 * day, 100 * day))

    @Test fun splitsTheNotesIntoPoints() = assertEquals(
        listOf("First.", "Second goes on here.", "Nested.", "A paragraph."),
        Releases.notes("\r\n- First.\r\n- Second\r\n  goes on here.\r\n  - Nested.\r\n\r\nA paragraph.\r\n"))

    @Test fun showsNotesAsPlainText() = assertEquals(
        listOf("What's new", "See updroid.app and the README for Update."),
        Releases.notes("## What's new\n\n- See [updroid.app](https://updroid.app) and the `README` for **Update**."))

    @Test fun keepsHyphensAndStarsInsideAPoint() =
        assertEquals(listOf("A sign-in page - or 2 * 3"), Releases.notes("- A sign-in page - or 2 * 3"))

    @Test fun limitsLongNotes() {
        assertEquals(40, Releases.notes("- x\n".repeat(500)).size)
        assertEquals(601, Releases.notes("- " + "x".repeat(5000)).single().length)
    }

    @Test fun emptyNotesHaveNoPoints() = assertTrue(Releases.notes("\n \n").isEmpty())

    @Test fun downloadsOnlyFromGitHub() {
        assertTrue(Releases.mayDownloadFrom("https", "github.com"))
        assertTrue(Releases.mayDownloadFrom("https", "release-assets.githubusercontent.com"))
        assertFalse(Releases.mayDownloadFrom("http", "github.com"))
        assertFalse(Releases.mayDownloadFrom("https", "github.com.example.com"))
        assertFalse(Releases.mayDownloadFrom("https", "evilgithubusercontent.com"))
        assertFalse(Releases.mayDownloadFrom("https", "example.com"))
    }
}
