package app.updroid

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAppsTest {

    @Test
    fun readsTheUpdateScreens() {
        for (pkg in listOf("com.android.settings", "com.android.vending", "com.google.android.gms",
            "com.google.android.permissioncontroller")) {
            assertTrue(pkg, UpdateApps.mayRead(pkg, "com.android.settings"))
        }
    }

    @Test
    fun readsTheAppTheRouteOpened() {
        assertTrue(UpdateApps.mayRead("com.maker.update", "com.maker.update"))
        assertFalse(UpdateApps.mayRead("com.maker.update", "com.android.settings"))
    }

    @Test
    fun neverReadsAnotherApp() {
        for (expected in listOf("com.android.vending", "", null)) {
            for (pkg in listOf("com.whatsapp", "com.google.android.gm", "com.android.systemui",
                "com.google.android.apps.nexuslauncher", "app.updroid", "android")) {
                assertFalse(pkg, UpdateApps.mayRead(pkg, expected))
            }
        }
    }

    /** Before a route is known, a window without a package name isn't taken for its app. */
    @Test
    fun neverReadsAWindowWithoutAName() {
        for (expected in listOf("com.android.vending", "", null)) {
            assertFalse(UpdateApps.mayRead(null, expected))
            assertFalse(UpdateApps.mayRead("", expected))
        }
    }
}
