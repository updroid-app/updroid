package app.updroid

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenedByUserTest {
    private val opened = OpenedByUser()

    @Test fun openedFromHomeOrRecentsStops() {
        opened.pageOpened()
        opened.appInFront(home = false)
        opened.appInFront(home = true)
        assertTrue(opened.stopsRun(running = true))
    }

    @Test fun pageThatClosedByItselfOrByBackDoesNot() {
        opened.pageOpened()
        opened.appInFront(home = false)
        assertFalse(opened.stopsRun(running = true))
    }

    @Test fun restartedBeforeThePageShowsDoesNot() {
        opened.pageOpened()
        assertFalse(opened.stopsRun(running = true))
    }

    @Test fun anEarlierVisitToTheHomeScreenDoesNotCount() {
        opened.appInFront(home = true)
        opened.pageOpened()
        assertFalse(opened.stopsRun(running = true))
        opened.appInFront(home = true)
        opened.appInFront(home = false)
        assertFalse(opened.stopsRun(running = true))
    }

    @Test fun nothingToStopWithoutARun() {
        opened.appInFront(home = true)
        assertFalse(opened.stopsRun(running = false))
    }
}
