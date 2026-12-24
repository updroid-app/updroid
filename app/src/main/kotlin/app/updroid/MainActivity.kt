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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import java.util.Locale

/**
 * The UpDroid screen: five rows and a "Check All" button, and the auto-tap setup
 * steps in its place until auto-tap is on. The Play version asks for consent first,
 * and Check All covers three of its rows (see [Edition]). All drawn with Compose.
 */
class MainActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var spots: List<Spots.Spot>
    private lateinit var prefs: SharedPreferences

    private enum class Page { MAIN, CONSENT, SETUP }

    /** What's showing: the rows, the Play version's consent screen or the setup steps. */
    private var page by mutableStateOf(Page.MAIN)

    /** The panel with a new UpDroid's notes is open. */
    private var showingUpdate by mutableStateOf(false)

    /** Bumped by [render]; the main screen reads it, so each bump redraws it. */
    private var frame by mutableIntStateOf(0)
    private var connectingSince = 0L

    /** For [sayEnd] alone: [render] keeps clearing the other one. */
    private val endHandler = Handler(Looper.getMainLooper())

    /** Back returns to the main screen from setup and from a reopened consent screen; elsewhere it works as usual. */
    private val backToMain = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            page = Page.MAIN
            render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(AutoTapService.PREFS, MODE_PRIVATE)
        spots = Spots.all()
        showingUpdate = savedInstanceState?.getBoolean(SHOWING_UPDATE) == true
        if (Edition.asksAtStart(BuildConfig.PLAY, Consent.answer(this))) page = Page.CONSENT
        onBackPressedDispatcher.addCallback(this, backToMain)
        setContent { Screen() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(SHOWING_UPDATE, showingUpdate)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Test hooks for the emulator checks in CI (debug builds only). "maker"
        // pretends the phone is another maker's; "green" hides the wallpaper colors
        // (before the first frame, which is when the colors are picked);
        // "autorun" starts Check All, which the service itself refuses on another
        // maker's phone (CI checks that); "update" shows a version as UpDroid's newest.
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (debuggable && intent.hasExtra("maker")) {
            Phone.setTestMaker(this, intent.getStringExtra("maker"))
            intent.removeExtra("maker")
        }
        if (debuggable && intent.hasExtra("green")) {
            Phone.setTestGreen(this, intent.getBooleanExtra("green", false))
            intent.removeExtra("green")
        }
        if (debuggable && intent.hasExtra("update")) {
            Updater.pretend(this, intent.getStringExtra("update"))
            intent.removeExtra("update")
        }
        Phone.load(this)
        // On another maker's phone too: a newer version may support it.
        Updater.onResume(this)
        // Updated since: the panel must not open by itself for a later version.
        if (Updater.found == null) showingUpdate = false
        if (debuggable && intent.getBooleanExtra("autorun", false) && AutoTapService.isOn()) {
            intent.removeExtra("autorun")
            AutoTapService.startRun()
        }
        render()
    }

    override fun onPause() {
        super.onPause()
        Updater.onPause()
        handler.removeCallbacksAndMessages(null)
        // Not endHandler: the end of a run opens this screen again, which pauses it for a
        // moment when it's already in front, and what sayEnd() has to say must survive that.
    }

    override fun onDestroy() {
        endHandler.removeCallbacksAndMessages(null)
        // UpDroid was closed: the service can keep it alive, but its update stops here.
        if (isFinishing) Updater.stop(this)
        super.onDestroy()
    }

    // ------------------------------------------------------------------

    private fun render() {
        handler.removeCallbacksAndMessages(null) // one refresh chain at a time
        if (page == Page.SETUP && AutoTapService.isOn()) page = Page.MAIN // setup finished
        // Leaving the first consent screen without an answer closes UpDroid.
        backToMain.isEnabled = page != Page.MAIN && !Edition.asksAtStart(BuildConfig.PLAY, Consent.answer(this))
        // Opening UpDroid during a run stops it: the X on the progress card can't be
        // reached by swiping in TalkBack or with a keyboard. When this screen shows by
        // itself (a page closed, say), the run goes on: see OpenedByUser.
        if (AutoTapService.userOpenedApp()) AutoTapService.stopRun()
        AutoTapService.takeEnd()?.let { sayEnd(it) }
        if (page == Page.SETUP) return
        frame++
        if (page == Page.CONSENT) return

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
        val need = Rows.needYou(spots.filter { checks(it) }.map { record(it) })
        val words = when {
            !finished -> getString(R.string.run_stopped)
            need == 0 -> getString(R.string.run_finished)
            else -> resources.getQuantityString(R.plurals.run_finished_need_you, need, need)
        }
        // After TalkBack has said this screen's name, or that would cut it off (1 s was too soon).
        @Suppress("DEPRECATION") // still the plain way to say something that isn't on screen
        val say = Runnable {
            // Not over another app, if the user has left by then.
            if (lifecycle.currentState == Lifecycle.State.RESUMED) window.decorView.announceForAccessibility(words)
        }
        endHandler.postDelayed(say, 2_500)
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
                        .verticalScroll(key(page) { rememberScrollState() }),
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
                        when (page) {
                            Page.MAIN -> MainContent(p, fonts)
                            Page.CONSENT -> ConsentContent(p, fonts)
                            Page.SETUP -> SetupContent(p, fonts)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ColumnScope.MainContent(p: Palette, fonts: Fonts) {
        @Suppress("UNUSED_VARIABLE") val drawn = frame // redraw on every render()
        Title(p, fonts)
        // The service state is read here, where each render() redraws, and passed
        // in: Compose cannot see it change, so the button must get it as arguments.
        // The rows get the time for the same reason: with nothing new passed in, Compose
        // skips them, and they'd still say "Never checked" after a run.
        val now = System.currentTimeMillis()
        val on = AutoTapService.isOn() && Edition.mayRun(BuildConfig.PLAY, Consent.answer(this@MainActivity))
        if (BuildConfig.PLAY && !on) {
            // Check All is off: the rows are all shortcuts, and turning it on is only an offer.
            SpotRows(spots, shortcuts = true, now = now, p = p, fonts = fonts)
            Spacer(Modifier.height(12.dp))
            TextLink(R.string.turn_on_autotap, 14.sp, p, fonts) {
                page = if (Consent.answer(this@MainActivity) == true) Page.SETUP else Page.CONSENT
                render()
            }
            return
        }
        SpotRows(spots.filter { checks(it) }, shortcuts = false, now = now, p = p, fonts = fonts)
        Spacer(Modifier.height(24.dp))
        MainButton(AutoTapService.isRunning(), on, p, fonts)
        UpdateOffer(p, fonts)
        val others = spots.filterNot { checks(it) }
        if (others.isEmpty()) return
        Text(stringResource(R.string.check_yourself),
            style = TextStyle(fontSize = 14.sp, fontFamily = fonts.medium, color = p.muted),
            modifier = Modifier.semantics { heading() }.padding(start = 8.dp, top = 32.dp, bottom = 10.dp))
        SpotRows(others, shortcuts = true, now = now, p = p, fonts = fonts)
    }

    /** Check All checks this row itself. */
    private fun checks(spot: Spots.Spot) = Edition.checks(BuildConfig.PLAY, spot.id)

    /** A group of rows, joined like one card. */
    @Composable
    private fun SpotRows(group: List<Spots.Spot>, shortcuts: Boolean, now: Long, p: Palette, fonts: Fonts) {
        group.forEachIndexed { i, spot ->
            SpotRow(spot, i == 0, i == group.lastIndex, shortcuts, now, p, fonts)
            if (i < group.lastIndex) Spacer(Modifier.height(2.dp))
        }
    }

    /** A quiet button: text only, in the middle, with a full-size touch area. */
    @Composable
    private fun ColumnScope.TextLink(label: Int, size: TextUnit, p: Palette, fonts: Fonts, onClick: () -> Unit) {
        val shape = RoundedCornerShape(24.dp)
        TextButton(
            onClick = onClick,
            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp).focusOutline(p.fg, shape),
            shape = shape,
            colors = ButtonDefaults.textButtonColors(contentColor = p.line),
        ) {
            Text(stringResource(label), style = TextStyle(fontSize = size, fontFamily = fonts.medium))
        }
    }

    // ------------------------------------------------------------------
    // A new version of UpDroid itself (Updater finds and installs it)
    // ------------------------------------------------------------------

    /** The line, once a newer version has been found, and its panel when it's open. */
    @Composable
    private fun ColumnScope.UpdateOffer(p: Palette, fonts: Fonts) {
        val new = Updater.found ?: return
        UpdateLine(new, p, fonts)
        if (showingUpdate) UpdatePanel(new, p, fonts)
    }

    /** Under Check All, so nothing moves when it appears. The whole line is one button. */
    @Composable
    private fun ColumnScope.UpdateLine(new: NewVersion, p: Palette, fonts: Fonts) {
        val shape = RoundedCornerShape(24.dp)
        val available = stringResource(R.string.update_available, new.name)
        val whatsNew = stringResource(R.string.whats_new)
        Spacer(Modifier.height(8.dp))
        TextButton(
            // Not over a run: Check All opens other screens.
            onClick = { if (!AutoTapService.isRunning()) showingUpdate = true },
            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp).focusOutline(p.fg, shape),
            shape = shape,
        ) {
            Text(
                buildAnnotatedString {
                    append("$available • ")
                    withStyle(SpanStyle(color = p.line, fontFamily = fonts.medium)) { append(whatsNew) }
                },
                style = TextStyle(fontSize = 14.sp, fontFamily = fonts.body, color = p.muted, textAlign = TextAlign.Center),
                modifier = Modifier.semantics { contentDescription = "$available. $whatsNew" },
            )
        }
    }

    /** Slides up with the notes and Update, which becomes the download's progress. Closing it stops a download. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun UpdatePanel(new: NewVersion, p: Palette, fonts: Fonts) {
        val body = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, fontFamily = fonts.body, color = p.muted)
        val step = Updater.step
        // One each, so Android's switch isn't explained half scrolled away. Not one inside key():
        // Compose 1.13 then crashes when the progress bar appears.
        val notesScroll = rememberScrollState()
        val allowScroll = rememberScrollState()
        ModalBottomSheet(
            onDismissRequest = {
                showingUpdate = false
                Updater.stop(this@MainActivity)
            },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded), // never half open
            ),
            containerColor = p.surface,
            contentColor = p.fg,
        ) {
            // The panel is a window of its own, where Android would put a whiter strip
            // behind the three navigation buttons.
            val view = LocalView.current
            SideEffect {
                generateSequence(view.parent) { it.parent }.filterIsInstance<DialogWindowProvider>()
                    .firstOrNull()?.window?.isNavigationBarContrastEnforced = false
            }
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
                // Long notes scroll, and the button stays in view under them.
                Column(Modifier.weight(1f, fill = false).verticalScroll(if (step == UpdateStep.ALLOW) allowScroll else notesScroll)) {
                    Text(
                        if (step == UpdateStep.ALLOW) stringResource(R.string.allow_update_title)
                        else stringResource(R.string.whats_new_in, new.name),
                        style = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontFamily = fonts.title, color = p.fg),
                        modifier = Modifier.semantics { heading() }.padding(bottom = 16.dp),
                    )
                    if (step == UpdateStep.ALLOW) Text(stringResource(R.string.allow_update_body), style = body)
                    else new.notes.forEach { note ->
                        Row(Modifier.semantics(mergeDescendants = true) {}.padding(bottom = 10.dp)) {
                            Text("•", style = body, modifier = Modifier.clearAndSetSemantics {}.padding(end = 10.dp))
                            Text(note, style = body)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                if (step == UpdateStep.DOWNLOADING) {
                    DownloadBar(p)
                    Spacer(Modifier.height(16.dp))
                }
                if (step == UpdateStep.DOWNLOAD_FAILED || step == UpdateStep.INSTALL_FAILED) {
                    Text(
                        stringResource(if (step == UpdateStep.DOWNLOAD_FAILED) R.string.couldnt_download
                            else R.string.couldnt_install),
                        style = body.copy(color = p.warn),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(bottom = 12.dp),
                    )
                }
                // One button that changes, so TalkBack and the keyboard stay on it.
                val downloading = step == UpdateStep.DOWNLOADING
                WideButton(
                    when (step) {
                        UpdateStep.READY -> R.string.update
                        UpdateStep.ALLOW -> R.string.open_settings
                        UpdateStep.DOWNLOADING -> R.string.downloading_tap_to_stop
                        else -> R.string.try_again
                    },
                    if (downloading) p.bg else p.button, if (downloading) p.fg else p.onButton, p, fonts,
                    announce = downloading,
                ) {
                    when (step) {
                        UpdateStep.ALLOW -> Updater.openSettings(this@MainActivity)
                        UpdateStep.DOWNLOADING -> Updater.stop(this@MainActivity)
                        else -> Updater.update(this@MainActivity)
                    }
                }
            }
        }
    }

    @Composable
    private fun DownloadBar(p: Palette) {
        val size = Modifier.fillMaxWidth().height(4.dp)
        val done = Updater.progress
        if (done == null) LinearProgressIndicator(modifier = size, color = p.line, trackColor = p.bg)
        else LinearProgressIndicator(progress = { done }, modifier = size, color = p.line, trackColor = p.bg,
            gapSize = 0.dp, drawStopIndicator = {})
    }

    // ------------------------------------------------------------------
    // The Play version's consent screen
    // ------------------------------------------------------------------

    @Composable
    private fun ColumnScope.ConsentContent(p: Palette, fonts: Fonts) {
        val title = stringResource(R.string.consent_title)
        val body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontFamily = fonts.body, color = p.muted)
        Text(title,
            style = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontFamily = fonts.title, color = p.fg),
            modifier = Modifier.semantics { heading(); paneTitle = title }.padding(start = 8.dp, end = 8.dp, bottom = 14.dp))
        Text(stringResource(R.string.consent_what), style = body,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 14.dp))
        Text(stringResource(R.string.consent_how), style = body,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 24.dp))
        Promise(R.string.consent_when_title, R.string.consent_when, first = true, p = p, fonts = fonts)
        Spacer(Modifier.height(2.dp))
        Promise(R.string.consent_where_title, R.string.consent_where, p = p, fonts = fonts)
        Spacer(Modifier.height(2.dp))
        Promise(R.string.consent_data_title, R.string.consent_data, last = true, p = p, fonts = fonts)
        Spacer(Modifier.height(24.dp))
        WideButton(R.string.agree, p.button, p.onButton, p, fonts) { answerConsent(true) }
        Spacer(Modifier.height(4.dp))
        TextLink(R.string.not_now, 17.sp, p, fonts) { answerConsent(false) }
        Text(stringResource(R.string.not_now_note),
            style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontFamily = fonts.body, color = p.muted,
                textAlign = TextAlign.Center),
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = 4.dp, end = 24.dp))
    }

    private fun answerConsent(agreed: Boolean) {
        Consent.save(this, agreed)
        page = if (agreed && !AutoTapService.isOn()) Page.SETUP else Page.MAIN
        render()
    }

    @Composable
    private fun Promise(title: Int, body: Int, first: Boolean = false, last: Boolean = false,
                        p: Palette, fonts: Fonts) {
        val top = if (first) 24.dp else 6.dp
        val bottom = if (last) 24.dp else 6.dp
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(top, top, bottom, bottom))
                .background(p.surface)
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(stringResource(title),
                style = TextStyle(fontSize = 17.sp, fontFamily = fonts.body, color = p.fg))
            Text(stringResource(body),
                style = TextStyle(fontSize = 14.sp, fontFamily = fonts.body, color = p.muted))
        }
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
            if (Updater.found != null) Spacer(Modifier.height(12.dp))
            UpdateOffer(p, fonts)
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
                    page = Page.MAIN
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
        if (BuildConfig.PLAY) {
            // Android restricts this switch only for apps installed from outside a store.
            SetupStep(1, R.string.step3_title, R.string.step3_path, R.string.step3_spoken, R.string.open_accessibility,
                first = true, last = true, p = p, fonts = fonts, only = true) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            return
        }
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
                          p: Palette, fonts: Fonts, only: Boolean = false, action: () -> Unit) {
        val top = if (first) 24.dp else 6.dp
        val bottom = if (last) 24.dp else 6.dp
        // A step on its own has no number.
        val spoken = if (only) stringResource(title) + ". " + stringResource(spokenPath)
            else stringResource(R.string.step_spoken, n, SETUP_STEPS, stringResource(title), stringResource(spokenPath))
        val spokenButton = if (only) stringResource(button)
            else stringResource(R.string.step_button_spoken, stringResource(button), n)
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(top, top, bottom, bottom))
                .background(p.surface)
                .padding(16.dp),
        ) {
            Row(Modifier.clearAndSetSemantics { contentDescription = spoken },
                verticalAlignment = Alignment.CenterVertically) {
                if (!only) Box(Modifier.align(Alignment.Top).size(40.dp).background(p.iconBg, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text(n.toString(),
                        style = TextStyle(fontSize = 16.sp, fontFamily = fonts.medium, color = p.iconFg))
                }
                Column(Modifier.padding(start = if (only) 4.dp else 16.dp)) {
                    Text(stringResource(title),
                        style = TextStyle(fontSize = 17.sp, fontFamily = fonts.body, color = p.fg))
                    Text(stringResource(path),
                        style = TextStyle(fontSize = 14.sp, fontFamily = fonts.body, color = p.muted))
                }
            }
            Button(
                onClick = action,
                // Two steps have the same button: its spoken name says which one.
                modifier = Modifier.padding(start = if (only) 4.dp else 56.dp, top = 12.dp)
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

    /** One row. [shortcut]: Check All doesn't cover it, so it shows no result, only that it opens a screen. */
    @Composable
    private fun SpotRow(spot: Spots.Spot, first: Boolean, last: Boolean, shortcut: Boolean, now: Long,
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
                val line = if (shortcut) shortcutLine(spot) else status(spot, record, now)
                if (line != null) Text(line,
                    style = TextStyle(fontSize = 14.sp, fontFamily = fonts.body,
                        color = if (!shortcut && Rows.warns(record)) p.warn else p.muted))
            }
            if (shortcut) {
                Icon(painterResource(R.drawable.ic_open), contentDescription = null,
                    modifier = Modifier.size(20.dp), tint = p.muted)
            } else if (Rows.showsTick(record, now)) {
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
                onClick = {
                    if (AutoTapService.isOn()) {
                        // The run must never meet Android's prompt for UpDroid's own update.
                        Updater.stop(this)
                        AutoTapService.startRun()
                    } else render()
                }
            }
            else -> {
                label = R.string.turn_on_autotap
                onClick = {
                    page = Page.SETUP
                    render()
                }
            }
        }
        WideButton(label, if (running) p.surface else p.button, if (running) p.fg else p.onButton, p, fonts, onClick = onClick)
    }

    @Composable
    private fun WideButton(
        label: Int, fill: Color, text: Color, p: Palette, fonts: Fonts,
        announce: Boolean = false, // TalkBack says the new label when it changes to this one
        onClick: () -> Unit,
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().focusOutline(p.fg, RoundedCornerShape(32.dp))
                .semantics { if (announce) liveRegion = LiveRegionMode.Polite },
            shape = RoundedCornerShape(32.dp),
            colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = text),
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

    /** A shortcut row's second line: its version, or for Play Store the way to its update button. */
    private fun shortcutLine(spot: Spots.Spot): String? =
        if (spot.id == "playstore") getString(R.string.playstore_path) else version(spot)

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
        const val SETUP_STEPS = 3
        const val SHOWING_UPDATE = "showingUpdate"

        /** Open in a fresh task, so an app that's already open (Play Store) goes to the page asked for. */
        const val FRESH = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
    }
}

/** Marks the control a keyboard is on: Material's own highlight is too faint to see. Goes before clickable. */
@Composable
private fun Modifier.focusOutline(color: Color, shape: Shape): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }
        .border(3.dp, if (focused) color else Color.Transparent, shape)
}

private class Fonts(val body: FontFamily, val title: FontFamily, val medium: FontFamily)
