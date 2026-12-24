package app.updroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditionTest {
    private val ids = listOf("system", "mainline", "services", "playstore", "apps")

    @Test fun gitHubVersionChecksEverything() =
        assertEquals(ids, ids.filter { Edition.checks(false, it) })

    @Test fun playVersionLeavesSystemUpdateAndPlayStoreToTheUser() =
        assertEquals(listOf("mainline", "services", "apps"), ids.filter { Edition.checks(true, it) })

    @Test fun playVersionRunsOnlyAfterAgree() {
        assertFalse(Edition.mayRun(true, null))
        assertFalse(Edition.mayRun(true, false))
        assertTrue(Edition.mayRun(true, true))
    }

    @Test fun gitHubVersionNeverAsks() {
        assertTrue(Edition.mayRun(false, null))
        assertFalse(Edition.asksAtStart(false, null))
    }

    @Test fun notNowIsNotAskedAgain() {
        assertTrue(Edition.asksAtStart(true, null))
        assertFalse(Edition.asksAtStart(true, false))
        assertFalse(Edition.asksAtStart(true, true))
    }

    @Test fun onlyThePlayVersionLeavesUnmatchedComponentsToTheUser() {
        assertTrue(Edition.unmatchedNeedsUser(true))
        assertFalse(Edition.unmatchedNeedsUser(false))
    }

    @Test fun playRowsNeverUseTheService() {
        assertFalse(Edition.rowsUseService(true))
        assertTrue(Edition.rowsUseService(false))
    }
}
