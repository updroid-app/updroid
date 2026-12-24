package app.updroid

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * The UpDroid screen: five rows and a "Check All" button, and the auto-tap setup
 * steps in its place until auto-tap is on. All drawn with Compose.
 */
class MainActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var spots: List<Spots.Spot>
    private lateinit var prefs: SharedPreferences
    /** The setup steps are showing instead of the rows. */
    private var showingSetup by mutableStateOf(false)

    /** Bumped by [render]; the main screen reads it, so each bump redraws it. */
    private var frame by mutableIntStateOf(0)
    private var connectingSince = 0L

    /** When the user opened UpDroid during a run, 0 if they didn't: that stops the run. */
    private var openedDuringRun = 0L

    /** Back on the setup screen returns to the main screen; elsewhere Back works as usual. */
    private val backFromSetup = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            showingSetup = false
            render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(AutoTapService.PREFS, MODE_PRIVATE)
        spots = Spots.all()
        onBackPressedDispatcher.addCallback(this, backFromSetup)
        setContent { Screen() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Read before a run can start below: only a run already under way counts.
        openedDuringRun = if (AutoTapService.isRunning()) System.currentTimeMillis() else 0
        // Test hooks for the emulator checks in CI (debug builds only). "maker"
        // pretends the phone is another maker's; "green" hides the wallpaper colors
        // (before the first frame, which is when the colors are picked);
        // "autorun" starts Check All, which the service itself refuses on another
        // maker's phone (CI checks that).
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (debuggable && intent.hasExtra("maker")) {
            Phone.setTestMaker(this, intent.getStringExtra("maker"))
            intent.removeExtra("maker")
        }
        if (debuggable && intent.hasExtra("green")) {
            Phone.setTestGreen(this, intent.getBooleanExtra("green", false))
            intent.removeExtra("green")
        }
        Phone.load(this)
        if (debuggable && intent.getBooleanExtra("autorun", false) && AutoTapService.isOn()) {
            intent.removeExtra("autorun")
            AutoTapService.startRun()
        }
        render()
    }

    override fun onPause() {
        super.onPause()
        openedDuringRun = 0
        handler.removeCallbacksAndMessages(null)
    }

    // ------------------------------------------------------------------

    private fun render() {
        handler.removeCallbacksAndMessages(null) // one refresh chain at a time
        if (showingSetup && AutoTapService.isOn()) showingSetup = false // setup finished
        backFromSetup.isEnabled = showingSetup
        // Opening UpDroid during a run stops it: the X on the progress card can't be
        // reached by swiping in TalkBack or with a keyboard. It must stay open a moment
        // first, as UpDroid's own Back presses can show this screen in passing.
        if (openedDuringRun != 0L && AutoTapService.isRunning()) {
            if (System.currentTimeMillis() - openedDuringRun < STAYED_OPEN_MS || AutoTapService.justWentBack()) {
                frame++
                handler.postDelayed({ render() }, 200)
                return
            }
            AutoTapService.stopRun()
        }
        AutoTapService.takeEnd()?.let { sayEnd(it) }
        if (showingSetup) return
        frame++

        // During a run, and right after an install or reboot while Android is still
        // connecting the service, refresh every second.
        // Waiting for the connection stops after 30 s (the service can stay switched on
        // in Settings but not running until it's toggled).
        val connecting = !AutoTapService.isOn() && enabledInSettings()
        if (!connecting) connectingSince = 0
        else if (connectingSince == 0L) connectingSince = System.currentTimeMillis()
        if (AutoTapService.isRunning()
            || (connecting && System.currentTimeMillis() - connectingSince < 30_000)) {
            handler.postDelayed({ render() }, 1000)
        }
    }

    /** TalkBack says how Check All ended; without a screen reader this does nothing. */
    private fun sayEnd(finished: Boolean) {
        val need = Rows.needYou(spots.map { record(it) })
        val words = when {
            !finished -> getString(R.string.run_stopped)
            need == 0 -> getString(R.string.run_finished)
            else -> resources.getQuantityString(R.plurals.run_finished_need_you, need, need)
        }
        // After TalkBack has said this screen's name, or that would cut it off.
        val root = window.decorView
        @Suppress("DEPRECATION") // still the plain way to say something that isn't on screen
        root.postDelayed({ root.announceForAccessibility(words) }, 1_000)
    }

    /** Auto-tap is switched on in Settings, though the service may not be connected yet. */
    private fun enabledInSettings(): Boolean {
        val on = Settings.Secure.getString(contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return on != null && on.contains("$packageName/")
    }

    // ------------------------------------------------------------------
    // The main screen
    // ------------------------------------------------------------------

    @Composable
    private fun Screen() {
        val dark = isSystemInDarkTheme()
        // Built once per theme, not on every redraw. A new wallpaper restarts the activity.
        val p = remember(dark) { Palette.of(this, dark) }
        // Android 13 and 14 paint the bars themselves; from 15 on the screen shows through.
        SideEffect {
            @Suppress("DEPRECATION")
            window.statusBarColor = p.bg.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = p.bg.toArgb()
        }
        // The fonts the old Views screens used: the theme's text font, plain sans-serif
        // for the title and sans-serif-medium for the button.
        val fonts = remember {
            Fonts(
                body = FontFamily(TextView(this).typeface ?: android.graphics.Typeface.DEFAULT),
                title = FontFamily(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)),
                medium = FontFamily(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)),
            )
        }
        @Suppress("UNUSED_VARIABLE") val drawn = frame // the maker is known only once render() has run
        val supported = Maker.supported(Phone.maker())
        MaterialTheme(colorScheme = p.scheme) {
            Box(Modifier.fillMaxSize().background(p.bg)) {
                Column(
                    Modifier.fillMaxSize()
                        // Insets first, so the scrolling area itself stays clear of the
                        // status bar and the gesture bar and nothing scrolls under them.
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        // A fresh scroll position for each screen.
                        .verticalScroll(key(showingSetup) { rememberScrollState() }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = if (supported) Arrangement.Top else Arrangement.Center,
                ) {
                    if (!supported) {
                        PixelOnly(p, fonts)
                        return@Column
                    }
                    // On a tablet, an unfolded phone or in landscape, keep the content at
                    // most 600 dp wide and centered rather than stretched edge to edge.
                    Column(
                        Modifier.widthIn(max = 600.dp).fillMaxWidth()
                            .padding(start = 16.dp, top = 32.dp, end = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.Top,
                    ) {
                        if (showingSetup) SetupContent(p, fonts) else MainContent(p, fonts)
                    }
                }
            }
        }
    }

    @Composable
    private fun MainContent(p: Palette, fonts: Fonts) {
        @Suppress("UNUSED_VARIABLE") val drawn = frame // redraw on every render()
        Title(p, fonts)
        val now = System.currentTimeMillis()
        spots.forEachIndexed { i, spot ->
            SpotRow(spot, i == 0, i == spots.lastIndex, now, p, fonts)
            if (i < spots.lastIndex) Spacer(Modifier.height(2.dp))
        }
        Spacer(Modifier.height(24.dp))
        // The service state is read here, where each render() redraws, and passed
        // in: Compose cannot see it change, so the button must get it as arguments.
        MainButton(AutoTapService.isRunning(), AutoTapService.isOn(), p, fonts)
    }

    /** On a phone not made by Google, this is all UpDroid shows: no rows, no Check All, no setup. */
    @Composable
    private fun PixelOnly(p: Palette, fonts: Fonts) {
        Column(Modifier.widthIn(max = 400.dp).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            // The launcher icon's two layers, cropped as a round launcher icon: the middle
            // 72 of 108 units show.
            Box(Modifier.size(112.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_bg), contentDescription = null,
                    modifier = Modifier.requiredSize(168.dp))
                Image(painterResource(R.drawable.ic_launcher_fg), contentDescription = null,
                    modifier = Modifier.requiredSize(168.dp))
            }
            Text(stringResource(R.string.pixel_only_title),
                style = TextStyle(fontSize = 28.sp, fontFamily = fonts.title, color = p.fg,
                    textAlign = TextAlign.Center),
                modifier = Modifier.semantics { heading() }.padding(top = 28.dp, bottom = 12.dp))
            Text(stringResource(R.string.pixel_only_body),
                style = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontFamily = fonts.body,
                    color = p.muted, textAlign = TextAlign.Center))
        }
    }

    // ------------------------------------------------------------------
    // Setup: the steps Android needs before auto-tap can work
    // ------------------------------------------------------------------

    @Composable
    private fun SetupContent(p: Palette, fonts: Fonts) {
        val backLabel = stringResource(R.string.back)
        val title = stringResource(R.string.turn_on_autotap)
        Text(
            "\u2190",
            style = TextStyle(fontSize = 26.sp, fontFamily = fonts.body, color = p.fg),
            modifier = Modifier
                .focusOutline(p.line, RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) {
                    showingSetup = false
                    render()
                }
                .semantics { contentDescription = backLabel }
                .padding(start = 8.dp, end = 8.dp, bottom = 16.dp),
        )
        Text(
            title,
            style = TextStyle(fontSize = 34.sp, fontFamily = fonts.title, color = p.fg),
            // The pane title makes TalkBack say that the screen changed.
            modifier = Modifier.semantics { heading(); paneTitle = title }.padding(start = 8.dp, bottom = 24.dp),
        )
        // Android only shows "Allow restricted settings" after you've tried
        // to turn the service on once, so the steps go in this order.
        SetupStep(1, R.string.step1_title, R.string.step1_path, R.string.step1_spoken, R.string.open_accessibility,
            first = true, last = false, p = p, fonts = fonts) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        Spacer(Modifier.height(2.dp))
        SetupStep(2, R.string.step2_title, R.string.step2_path, R.string.step2_spoken, R.string.open_app_info,
            first = false, last = false, p = p, fonts = fonts) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")))
        }
        Spacer(Modifier.height(2.dp))
        SetupStep(3, R.string.step3_title, R.string.step3_path, R.string.step3_spoken, R.string.open_accessibility,
            first = false, last = true, p = p, fonts = fonts) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    @Composable
    private fun SetupStep(n: Int, title: Int, path: Int, spokenPath: Int, button: Int, first: Boolean, last: Boolean,
                          p: Palette, fonts: Fonts, action: () -> Unit) {
        val top = if (first) 24.dp else 6.dp
        val bottom = if (last) 24.dp else 6.dp
        val spoken = stringResource(R.string.step_spoken, n, stringResource(title), stringResource(spokenPath))
        val spokenButton = stringResource(R.string.step_button_spoken, stringResource(button), n)
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(top, top, bottom, bottom))
                .background(p.surface)
                .padding(16.dp),
        ) {
            Row(Modifier.clearAndSetSemantics { contentDescription = spoken },
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.align(Alignment.Top).size(40.dp).background(p.iconBg, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text(n.toString(),
                        style = TextStyle(fontSize = 16.sp, fontFamily = fonts.medium, color = p.iconFg))
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Text(stringResource(title),
                        style = TextStyle(fontSize = 17.sp, fontFamily = fonts.body, color = p.fg))
                    Text(stringResource(path),
                        style = TextStyle(fontSize = 14.sp, fontFamily = fonts.body, color = p.muted))
                }
            }
            Button(
                onClick = action,
                // Two steps have the same button: its spoken name says which one.
                modifier = Modifier.padding(start = 56.dp, top = 12.dp)
                    .focusOutline(p.fg, RoundedCornerShape(20.dp))
                    .semantics { contentDescription = spokenButton },
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.button, contentColor = p.onButton),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(stringResource(button), style = TextStyle(fontSize = 15.sp, fontFamily = fonts.medium))
            }
        }
    }

    /** Long-press the title to share the last Check All report (and the last row tap's log). */
    @Composable
    private fun Title(p: Palette, fonts: Fonts) {
        val haptics = LocalHapticFeedback.current
        val shareLabel = stringResource(R.string.share_report)
        Text(
            stringResource(R.string.app_name),
            style = TextStyle(fontSize = 34.sp, fontFamily = fonts.title, color = p.fg),
            modifier = Modifier.fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        shareReport()
                    })
                }
                // TalkBack: double-tap and hold. Not a focus stop for the D-pad.
                .semantics { heading(); onLongClick(label = shareLabel) { shareReport(); true } }
                .padding(start = 8.dp, bottom = 24.dp),
        )
    }

    @Composable
    private fun SpotRow(spot: Spots.Spot, first: Boolean, last: Boolean, now: Long,
                        p: Palette, fonts: Fonts) {
        val top = if (first) 24.dp else 6.dp
        val bottom = if (last) 24.dp else 6.dp
        val record = record(spot)
        val shape = RoundedCornerShape(top, top, bottom, bottom)
        Row(
            Modifier.fillMaxWidth()
                .clip(shape)
                .background(p.surface)
                .focusOutline(p.line, shape)
                // A row is a shortcut to its screen and never runs the check. With
                // auto-tap on, screens with no direct link are reached by tapping
                // through to them; without it, the closest link opens.
                .clickable(onClickLabel = stringResource(R.string.open_row), role = Role.Button) {
                    // During Check All, opening a page would land under the running check.
                    if (!AutoTapService.isRunning() && !AutoTapService.startOne(spot.id)) {
                        openManually(spot)
                    }
                }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Two lines of text are about as tall as the icon, so this looks centered. In a
            // taller row the icon stays beside the title and the text grows down.
            Box(Modifier.align(Alignment.Top).size(40.dp).background(p.iconBg, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(spot.icon), contentDescription = null,
                    modifier = Modifier.size(24.dp), tint = p.iconFg)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
                Text(stringResource(spot.titleRes),
                    style = TextStyle(fontSize = 17.sp, fontFamily = fonts.body, color = p.fg))
                Text(status(spot, record, now),
                    style = TextStyle(fontSize = 14.sp, fontFamily = fonts.body,
                        color = if (Rows.warns(record)) p.warn else p.muted))
            }
            if (Rows.showsTick(record, now)) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = stringResource(R.string.checked),
                    modifier = Modifier.size(22.dp), tint = p.good)
            }
        }
    }

    @Composable
    private fun MainButton(running: Boolean, on: Boolean, p: Palette, fonts: Fonts) {
        val label: Int
        val onClick: () -> Unit
        when {
            running -> {
                label = R.string.checking_tap_to_stop
                onClick = {
                    AutoTapService.stopRun()
                    render()
                }
            }
            on -> {
                label = R.string.check_all
                // Auto-tap may have been switched off since this was drawn: then just redraw.
                onClick = { if (AutoTapService.isOn()) AutoTapService.startRun() else render() }
            }
            else -> {
                label = R.string.turn_on_autotap
                onClick = {
                    showingSetup = true
                    render()
                }
            }
        }
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().focusOutline(p.fg, RoundedCornerShape(32.dp)),
            shape = RoundedCornerShape(32.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (running) p.surface else p.button,
                contentColor = if (running) p.fg else p.onButton,
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
        ) {
            Text(stringResource(label), style = TextStyle(fontSize = 17.sp, fontFamily = fonts.medium))
        }
    }

    private fun shareReport() {
        var r = prefs.getString("report", null)
        val row = prefs.getString("report.row", null)
        if (row != null) r = (if (r == null) "" else "$r\n\n--- Last row tap ---\n") + row
        if (r == null) {
            Toast.makeText(this, R.string.run_check_all_first, Toast.LENGTH_SHORT).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.report_subject))
            .putExtra(Intent.EXTRA_TEXT, r)
        startActivity(Intent.createChooser(send, getString(R.string.share_report)))
    }

    // ------------------------------------------------------------------
    // What each row says (the wording itself is in Rows.kt)
    // ------------------------------------------------------------------

    /** The spot's last result, as the service saved it. */
    private fun record(spot: Spots.Spot) = Rows.Record(
        prefs.getLong(spot.id + ".time", 0),
        prefs.getBoolean(spot.id + ".ok", false),
        prefs.getString(spot.id + ".why", null),
    )

    private val words by lazy {
        Rows.Words(getString(R.string.never_checked), getString(R.string.just_now),
            getString(R.string.needs_you), getString(R.string.sign_in_to_play),
            getString(R.string.update_waiting), getString(R.string.restart_to_finish),
            getString(R.string.update_started), getString(R.string.updating_in_background))
    }

    /** "Android 17 (Nov 2026) • 5 min. ago" */
    private fun status(spot: Spots.Spot, record: Rows.Record, now: Long): String =
        Rows.status(record, version(spot), getString(spot.hint()), now, { time ->
            DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE).toString()
        }, words)

    /** The version to show for a row, or null when there's no single version. */
    private fun version(spot: Spots.Spot): String? = when (spot.id) {
        "system" -> Rows.systemVersion(Build.VERSION.RELEASE, Build.VERSION.SECURITY_PATCH, Locale.getDefault())
        "mainline" -> Rows.monthYear(packageVersion("com.google.android.modulemetadata"), Locale.getDefault())
        "playstore" -> Rows.playStoreVersion(packageVersion(Spots.PLAY_STORE))
        else -> null
    }

    private fun packageVersion(pkg: String): String? = try {
        packageManager.getPackageInfo(pkg, 0).versionName
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    private fun openManually(spot: Spots.Spot) {
        val learned = Spots.direct(this, spot)
        if (learned != null) {
            try {
                startActivity(learned.addFlags(FRESH))
                return
            } catch (e: ActivityNotFoundException) {
                Spots.forgetDirect(this, spot)
            } catch (e: SecurityException) {
                Spots.forgetDirect(this, spot)
            }
        }
        for (r in spot.routes) {
            if (!r.usable()) continue
            try {
                startActivity(Intent(r.intent).addFlags(FRESH))
                if (!r.exact) Toast.makeText(this, spot.hint(), Toast.LENGTH_LONG).show()
                return
            } catch (e: ActivityNotFoundException) {
            } catch (e: SecurityException) {
            }
        }
        Toast.makeText(this, getString(R.string.couldnt_open, getString(spot.titleRes)),
            Toast.LENGTH_SHORT).show()
    }

    private companion object {
        /** How long UpDroid must stay open during a run before that stops the run. */
        const val STAYED_OPEN_MS = 600L

        /** Open in a fresh task, so an app that's already open (Play Store) goes to the page asked for. */
        const val FRESH = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
    }
}

/** Marks the control a keyboard is on: Material's own highlight is too faint to see. Goes before clickable. */
@Composable
private fun Modifier.focusOutline(color: Color, shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(3.dp, color, shape) else Modifier)
}

private class Fonts(val body: FontFamily, val title: FontFamily, val medium: FontFamily)
