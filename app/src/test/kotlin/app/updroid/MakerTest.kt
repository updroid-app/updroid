package app.updroid

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MakerTest {

    private val others = listOf("samsung", "Samsung", "motorola", "OnePlus", "Xiaomi", "HUAWEI",
        "Amazon", "", null, "Googl", "Google Inc.", "Not Google")

    @Test
    fun googleIsOnlyGoogle() {
        assertTrue(Maker.isGoogle("Google"))
        assertTrue(Maker.isGoogle("google"))
        assertTrue(Maker.isGoogle(" GOOGLE "))
        for (m in others) assertFalse("$m", Maker.isGoogle(m))
    }

    /** The guard: a system update's install button is never pressed on another maker's phone. */
    @Test
    fun systemInstallOnlyOnGoogle() {
        assertTrue(Maker.pressesSystemInstall("Google"))
        for (m in others) assertFalse("$m", Maker.pressesSystemInstall(m))
    }

    @Test
    fun googleOnlyRoutesSkippedElsewhere() {
        assertTrue(Maker.usesRoute("Google", googleOnly = true))
        assertTrue(Maker.usesRoute("Google", googleOnly = false))
        for (m in others) {
            assertFalse("$m", Maker.usesRoute(m, googleOnly = true))
            assertTrue("$m", Maker.usesRoute(m, googleOnly = false))
        }
    }

    /** Samsung's "Download and install" is its check: not an update waiting until UpDroid checked. */
    @Test
    fun installMeansWaitingOnMakerPageOnlyAfterCheck() {
        assertFalse(Maker.installMeansWaiting("samsung", makerPage = true, checkRan = false))
        assertTrue(Maker.installMeansWaiting("samsung", makerPage = true, checkRan = true))
        // Google's own pages (Play system update) mean the same thing on every phone.
        assertTrue(Maker.installMeansWaiting("samsung", makerPage = false, checkRan = false))
        // A Pixel is unchanged.
        assertTrue(Maker.installMeansWaiting("Google", makerPage = true, checkRan = false))
        assertTrue(Maker.installMeansWaiting("Google", makerPage = true, checkRan = true))
    }

    @Test
    fun buttonAloneIsNoGreenTickOnMakerPage() {
        assertFalse(Maker.trustsButtonResult("motorola", makerPage = true))
        assertTrue(Maker.trustsButtonResult("motorola", makerPage = false))
        assertTrue(Maker.trustsButtonResult("Google", makerPage = true))
    }

    @Test
    fun pixelHintOnlyWhereItFits() {
        assertTrue(Maker.showsPixelHint("Google", systemSpot = true))
        assertFalse(Maker.showsPixelHint("samsung", systemSpot = true))
        assertTrue(Maker.showsPixelHint("samsung", systemSpot = false))
    }

    @Test
    fun supportedOnlyOnGoogleMade() {
        assertTrue(Maker.supported("Google"))
        assertTrue(Maker.supported("google"))
        for (m in others) assertFalse("$m", Maker.supported(m))
    }
}
