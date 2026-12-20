package app.updroid

import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * What the user sees during Check All: a colored frame around the screen,
 * and a small pill at the top saying which check is running, with an X to stop.
 * Both are Compose views in accessibility-overlay windows the service adds.
 */
internal class Overlay(private val c: Context, private val onCancel: Runnable) {

    private val wm: WindowManager = c.getSystemService(WindowManager::class.java)
    private var frame: View? = null
    private var card: View? = null
    private var owner: WindowOwner? = null

    // What the card says; setting them redraws it.
    private var line1 by mutableStateOf("")
    private var line2 by mutableStateOf("")

    fun show(step: String, title: String) {
        if (card == null) add()
        line1 = step
        line2 = title
    }

    /** True if a screen point falls on the card, so taps there would hit it. */
    fun covers(x: Int, y: Int): Boolean {
        val v = card ?: return false
        if (!v.isAttachedToWindow) return false
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return x >= loc[0] && x < loc[0] + v.width && y >= loc[1] && y < loc[1] + v.height
    }

    fun hide() {
        // Separately, so a frame that's already gone doesn't leave the card on screen.
        try {
            frame?.let { wm.removeView(it) }
        } catch (ignored: RuntimeException) {
        }
        try {
            card?.let { wm.removeView(it) }
        } catch (ignored: RuntimeException) {
        }
        frame = null
        card = null
        owner?.destroy()
        owner = null
    }

    private fun add() {
        val dark = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val accent = Color(if (dark) 0xFFA8C7FA else 0xFF0B57D0)
        val surface = Color(if (dark) 0xFF1E1F22 else 0xFFFFFFFF)
        val fg = Color(if (dark) 0xFFE3E3E3 else 0xFF1F1F1F)
        val muted = Color(if (dark) 0xFFC4C7C5 else 0xFF444746)
        val body = FontFamily(TextView(c).typeface ?: android.graphics.Typeface.DEFAULT)
        val medium = FontFamily(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL))
        val stop = c.getString(R.string.stop)
        val density = c.resources.displayMetrics.density
        // Leave room for the step number, the X and the screen edges.
        val maxTitle = (c.resources.displayMetrics.widthPixels / density - 140).dp

        // A service window has no activity, so the views get their own lifecycle and
        // saved state for Compose to run against.
        val o = WindowOwner().also { owner = it }

        try {
            addWindows(o, accent, surface, fg, muted, body, medium, stop, maxTitle)
        } catch (e: RuntimeException) {
            // A window the system refused: take down whatever was added and the
            // lifecycle, so nothing is left running and the next show() starts clean.
            hide()
            throw e
        }
    }

    private fun addWindows(
        o: WindowOwner, accent: Color, surface: Color, fg: Color, muted: Color,
        body: FontFamily, medium: FontFamily, stop: String, maxTitle: Dp,
    ) {
        // Frame: an outline around the whole screen. It lets touches through.
        val f = composeView(o) {
            Box(Modifier.fillMaxSize().border(4.dp, accent, RoundedCornerShape(28.dp)))
        }
        wm.addView(f, params(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            // Keep the screen on during a run: waits for a check aren't user activity.
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON))
        frame = f

        // A small pill at the top centre with the current step and an X.
        // It's kept small on purpose: the check buttons usually sit at the
        // bottom of the screen, and the Play Store's profile picture sits at
        // the top right, so the pill must cover neither.
        val pill = RoundedCornerShape(20.dp)
        val box = composeView(o) {
            Row(
                Modifier.shadow(6.dp, pill)
                    .background(surface, pill)
                    .border(2.dp, accent, pill)
                    .padding(start = 16.dp, top = 2.dp, end = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(line1, style = TextStyle(fontSize = 13.sp, fontFamily = body, color = muted))
                // Two lines at most, so a long status still fits at large font sizes.
                Text(line2,
                    style = TextStyle(fontSize = 14.sp, fontFamily = medium, color = fg),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = maxTitle).padding(start = 8.dp))
                Box(
                    Modifier.size(40.dp, 36.dp)
                        // The window never takes keys, so no focus highlight on the X
                        // (it showed when the phone was in key mode, as in CI).
                        .focusProperties { canFocus = false }
                        // No press tint, as before the move to Compose.
                        .clickable(interactionSource = null, indication = null, role = Role.Button) {
                            onCancel.run()
                        }
                        .semantics { contentDescription = stop },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("\u2715", style = TextStyle(fontSize = 16.sp, fontFamily = body, color = fg))
                }
            }
        }
        val cp = params(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0)
        cp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        cp.y = statusBarHeight() + dp(4)
        wm.addView(box, cp)
        card = box
    }

    private fun composeView(o: WindowOwner, content: @Composable () -> Unit) =
        ComposeView(c).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent(content)
        }

    private fun params(w: Int, h: Int, extraFlags: Int): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(w, h,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                or extraFlags,
            PixelFormat.TRANSLUCENT)
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        return p
    }

    private fun statusBarHeight(): Int {
        val top = wm.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.statusBars()).top
        return if (top > 0) top else dp(32)
    }

    private fun dp(v: Int): Int = Math.round(v * c.resources.displayMetrics.density)

    /** Lifecycle and saved state for the overlay's Compose views: resumed until [destroy]. */
    private class WindowOwner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

        init {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }
}
