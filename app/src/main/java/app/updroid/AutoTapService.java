package app.updroid;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Goes through the five update screens and presses their check buttons.
 *
 * It does nothing at all unless a run was started from the UpDroid screen.
 * It presses "check" style buttons, and when a check finds an update it presses
 * that update's download/install/update button. It never presses restart
 * buttons: a restart is left to the user. A screen that is already checking,
 * up to date, or installing counts as done.
 */
public class AutoTapService extends AccessibilityService {

    static final String PREFS = "updroid";

    private static final long POLL_MS = 350;
    private static final long SETTLE_MS = 900;        // after opening or tapping
    private static final long AFTER_CHECK_MS = 2000;  // let a check get going
    private static final int OPEN_TRIES = 12;         // ~4 s for a screen to appear
    private static final int REQUIRED_TRIES = 12;     // ~4 s for a button
    private static final int OPTIONAL_TRIES = 5;      // ~2 s
    private static final int DIRECT_TRIES = 5;        // ~2 s on a remembered screen
    private static final int DETAIL_TRIES = 15;       // ~5 s for a Play details page to load
    private static final int MAX_SCROLLS = 5;

    private static AutoTapService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Overlay overlay;
    private List<Spots.Spot> spots;
    private boolean running;
    private int step;

    // Per spot
    private List<Spots.Route> autoRoutes;
    private int routeIndex;
    private String expectPkg;     // package the opened screen should belong to
    private boolean opened;       // that package is on screen
    private String startScreen;   // first activity seen after opening
    private boolean direct;       // opened straight on the check screen
    private boolean directLearned; // ...because UpDroid remembered it (not a built-in route)
    private int tapIndex;
    private int tries;
    private int scrolls;
    private boolean scrollingBack;
    private int backScrolls;
    private boolean triedVia;
    private int disabledPolls;
    private String lastSig;       // screen texts last tick, to know when a page has settled
    private int stableTicks;
    private String homePkg;
    private String preLaunchSig;
    private String prevPkg;       // app the previous spot ended in
    private boolean single;       // one row tapped, not Check All: open its screen, press no check
    // Apps this spot may press in: the one its screen opened in, plus any that
    // UpDroid's own press brought up. Anything else (the home screen, an app
    // the user switched to) is never pressed in.
    private final java.util.Set<String> spotPkgs = new java.util.HashSet<>();
    private long lastPressAt;     // when UpDroid last pressed something
    private final OpenedByUser openedByUser = new OpenedByUser();
    private static Boolean lastEnd;   // see takeEnd()
    private long foreignSince;    // when another app came to the front, 0 if it hasn't
    // A listed app this soon after a press is ours. The list is fixed, so a long
    // window is safe, and slow hand-offs (Settings to Play services) still count.
    private static final long PRESS_HANDOFF_MS = 15_000;
    /** The only apps a spot may be handed off to: Google's update pages and installers. */
    private static final java.util.Set<String> HANDOFF_PKGS = new java.util.HashSet<>(java.util.Arrays.asList(
            "com.android.settings", "com.android.vending", "com.google.android.gms",
            "com.google.android.modulemetadata", "com.google.android.packageinstaller",
            "com.android.packageinstaller", "com.google.android.permissioncontroller",
            "com.android.permissioncontroller"));
    private static final long FOREIGN_MS = 4_000;       // how long another app may stay in front
    // Longer on the home screen and in Recents: opening UpDroid from there stops the run,
    // and finding its icon with TalkBack takes a while.
    private static final long HOME_MS = 30_000;
    private boolean foreignHome;  // the app in front since then is the home screen or Recents

    private String lastScreen;    // last full-screen activity seen, "pkg/class"
    private final StringBuilder report = new StringBuilder();
    private long runStart;
    // Play showed its sign-in page this run: its later pages are the same, even
    // when Play was already in front and the page's name couldn't be seen.
    private boolean playSignedOut;

    static boolean isOn() {
        return instance != null;
    }

    static boolean isRunning() {
        return instance != null && instance.running;
    }

    /** Called by the app's "Check All" button. */
    static boolean startRun() {
        // Pixel only for now: the app hides Check All elsewhere, and this
        // holds even if something calls it anyway.
        if (instance == null || !Maker.supported(Phone.maker())) return false;
        // The Play version runs only once the user has agreed, even if the service was
        // switched on in Settings without ever seeing the consent screen.
        if (!Edition.mayRun(BuildConfig.PLAY, Consent.answer(instance))) return false;
        instance.begin();
        return true;
    }

    /**
     * Called when a row is tapped: open just that screen (tapping through
     * menus where there's no direct link) and stay there. Never presses the
     * check; the user does that.
     */
    static boolean startOne(String spotId) {
        if (instance == null || instance.running || !Edition.rowsUseService(BuildConfig.PLAY)
                || !Maker.supported(Phone.maker())) return false;
        for (Spots.Spot s : Spots.all()) {
            if (s.id.equals(spotId)) {
                List<Spots.Spot> one = new ArrayList<>();
                one.add(s);
                instance.begin(one);
                return true;
            }
        }
        return false;
    }

    static void stopRun() {
        if (instance != null) instance.finish(false);
    }

    /** Asked by UpDroid's screen while it's in front: did the user open it during this run? */
    static boolean userOpenedApp() {
        return instance != null && instance.openedByUser.stopsRun(instance.running);
    }

    /** How the last Check All ended, for the main screen to say once: null, or whether it finished. */
    static Boolean takeEnd() {
        Boolean end = lastEnd;
        lastEnd = null;
        return end;
    }

    @Override
    protected void onServiceConnected() {
        Phone.load(this);
        instance = this;
        overlay = new Overlay(this, () -> finish(false));
        listen(false);
    }

    /**
     * UpDroid asks for screen events only during a run and ignores the screen at any
     * other time. (The manifest's event types are what a run uses.)
     */
    private void listen(boolean on) {
        try {
            android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return;
            info.eventTypes = on
                    ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED
                            | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                    : 0;
            setServiceInfo(info);
        } catch (RuntimeException e) {
            android.util.Log.w("UpDroid", "couldn't change event types: " + e);
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (overlay != null) overlay.hide();
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!running) return;
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) noteFront(activePackage());
        // Remember which activity is on screen.
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        if (event.getContentChangeTypes() != 0) return; // a pane change, not a new screen
        CharSequence pkg = event.getPackageName();
        CharSequence cls = event.getClassName();
        if (pkg == null || cls == null || getPackageName().contentEquals(pkg)) return;
        // Notifications, the shade and the home screen aren't the page we opened.
        if ("com.android.systemui".contentEquals(pkg) || (homePkg != null && homePkg.contentEquals(pkg))) return;
        String c = cls.toString();
        if (c.startsWith("android.widget.") || c.startsWith("android.view.")
                || isDialogClass(c) || c.startsWith("android.inputmethodservice.")) return;
        lastScreen = pkg + "/" + c;
    }

    /** Keeps track of whether the user went through the home screen or Recents: see OpenedByUser. */
    private void noteFront(String pkg) {
        if (pkg == null || "com.android.systemui".equals(pkg) || getPackageName().equals(pkg)) return;
        openedByUser.appInFront(isLauncher(pkg));
    }

    /** A dialog over a screen, not a screen: Android's and androidx's dialog classes. */
    private static boolean isDialogClass(String c) {
        return (c.startsWith("android.app.") || c.startsWith("androidx.appcompat.app.")
                || c.startsWith("com.google.android.material.dialog."))
                && c.contains("Dialog");
    }

    @Override
    public void onInterrupt() {
        // Sent when another feedback service (e.g. TalkBack) speaks. Not a reason to stop.
    }

    // ------------------------------------------------------------------
    // The run
    // ------------------------------------------------------------------

    private void begin() {
        begin(Spots.checked());
    }

    private void begin(List<Spots.Spot> list) {
        handler.removeCallbacksAndMessages(null);
        spots = list;
        single = list.size() == 1;
        report.setLength(0);
        runStart = System.currentTimeMillis();
        playSignedOut = false;
        log("UpDroid " + BuildConfigInfo.version(this) + ", Android " + android.os.Build.VERSION.RELEASE
                + ", " + android.os.Build.MODEL + ", " + Locale.getDefault());
        homePkg = homePackage();
        openedByUser.pageOpened();
        listen(true);
        // No events reached UpDroid since the last run: nodes Android cached then are stale.
        clearCache();
        running = true;
        lastEnd = null;
        step = -1;
        nextStep();
    }

    /** Like tick(): an odd screen while opening the next spot fails that spot, not the service. */
    private void nextStep() {
        try {
            nextStepInner();
        } catch (RuntimeException e) {
            logError(e);
            if (running && step >= 0 && step < spots.size()) fail(spots.get(step), "error");
            else finish(false);
        }
    }

    private void nextStepInner() {
        saveReport();
        if (!running) return;
        step++;
        if (step >= spots.size()) {
            finish(true);
            return;
        }
        Spots.Spot spot = spots.get(step);
        log("");
        log("== " + spot.title);
        detailQueue.clear();
        detailNames.clear();
        detailMode = false;
        detailStarted = false;
        detailMissed = false;
        detailUnmatched = false;
        listedChecked = false;
        listedSweep = false;
        String title = getString(spot.titleRes);
        overlay.show(single ? getString(R.string.opening) : (step + 1) + "/" + spots.size(), title,
                single ? getString(R.string.opening) + " " + title
                        : getString(R.string.progress_spoken, step + 1, spots.size(), title));

        // Routes that aren't the real page (Settings home etc.) are only for
        // opening a row by hand: auto-tap has no way to navigate from there.
        autoRoutes = new ArrayList<>();
        // Google's own pages are left out on other makers' phones (Maker.usesRoute).
        for (Spots.Route r : spot.routes) if (r.exact && r.usable()) autoRoutes.add(r);
        routeIndex = 0;

        Intent learned = Spots.direct(this, spot);
        if (learned != null && launch(learned, "remembered screen")) {
            direct = true;
            directLearned = true;
        } else {
            if (learned != null) Spots.forgetDirect(this, spot);
            direct = false;
            if (!openNextRoute()) {
                fail(spot, "didn't open");
                return;
            }
        }
        startTaps();
    }

    /** Opens the next auto route. False when there are none left. */
    private boolean openNextRoute() {
        while (routeIndex < autoRoutes.size()) {
            Spots.Route r = autoRoutes.get(routeIndex++);
            if (launch(r.intent, describe(r.intent))) {
                direct = r.end;
                directLearned = false;
                return true;
            }
        }
        return false;
    }

    private boolean launch(Intent intent, String what) {
        Intent i = new Intent(intent)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        expectPkg = targetPackage(i);
        if (expectPkg == null) {
            // Android may hide who handles it from us; try anyway.
            log("no handler visible for " + what + ", trying anyway");
            expectPkg = "";
        }
        try {
            prevPkg = lastScreen == null ? prevPkg : lastScreen.substring(0, lastScreen.indexOf('/'));
            lastScreen = null;
            preLaunchSig = snapshot().sig;
            openedByUser.pageOpened();
            startActivity(i);
            lastPressAt = System.currentTimeMillis();   // apps it hands off to are this spot's
            log("opening " + what);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            log("can't open " + what + ": " + e.getClass().getSimpleName());
            return false;
        }
    }

    private String targetPackage(Intent i) {
        if (i.getComponent() != null) {
            try {
                getPackageManager().getActivityInfo(i.getComponent(), 0);
                return i.getComponent().getPackageName();
            } catch (Exception e) {
                return null;
            }
        }
        ResolveInfo ri = getPackageManager().resolveActivity(i, 0);
        if (ri == null || ri.activityInfo == null) return null;
        // A chooser means several apps could open it; we don't know which.
        if ("android".equals(ri.activityInfo.packageName)) return "";
        return ri.activityInfo.packageName;
    }

    private void startTaps() {
        Spots.Spot spot = spots.get(step);
        opened = false;
        startScreen = null;
        tapIndex = direct ? checkIndex(spot) : 0;
        awaited = false;
        checkPressed = false;
        awaitPkg = null;          // never the last spot's (or last run's) app
        spotPkgs.clear();
        foreignSince = 0;
        pressedScreen = null;
        installPresses = 0;
        installStarted = false;
        wifiNoted = false;
        pressedInstalls.clear();
        resetTap();
        handler.postDelayed(this::tick, SETTLE_MS);
    }

    private void resetTap() {
        tries = 0;
        scrolls = 0;
        scrollingBack = false;
        backScrolls = 0;
        triedVia = false;
        disabledPolls = 0;
        stableTicks = 0;
        lastSig = null;
    }

    /** Never let one odd screen crash the whole run: log it and move on. */
    private void tick() {
        try {
            tickInner();
        } catch (RuntimeException e) {
            logError(e);
            if (running && step < spots.size()) fail(spots.get(step), "error");
        }
    }

    private void logError(RuntimeException e) {
        log("ERROR " + e + " at " + (e.getStackTrace().length > 0 ? e.getStackTrace()[0] : "?"));
    }

    /**
     * True when the app in front is one this spot may press in. Another app
     * in front (the user went Home, or switched apps) is waited out (see
     * foreignTooLong), then the spot ends as "Needs you". Unknown (no app window active, e.g.
     * the notification shade) counts as fine: SystemUI is never read anyway.
     */
    private boolean inSpotApp(Spots.Spot spot) {
        String active = activePackage();
        noteFront(active);
        if (active == null || spotPkgs.contains(active)) {
            foreignSince = 0;
            return true;
        }
        long now = System.currentTimeMillis();
        // Counted from UpDroid's last press, or from when the spot's first screen
        // appeared (a route that opens Settings, which then hands off, can be slow).
        long since = Math.max(lastPressAt, openedAt);
        if (now - since < PRESS_HANDOFF_MS && HANDOFF_PKGS.contains(active)) {
            // UpDroid's own press opened it (Settings handing off to Play services, say).
            spotPkgs.add(active);
            log("handed off to " + active);
            foreignSince = 0;
            return true;
        }
        boolean home = isLauncher(active);
        if (foreignSince == 0 || home != foreignHome) {
            foreignSince = now;
            foreignHome = home;
            log("another app is in front (" + active + "): not pressing");
        }
        return false;
    }

    /** Another app stayed in front too long: stop this spot. */
    private boolean foreignTooLong() {
        return foreignSince != 0
                && System.currentTimeMillis() - foreignSince >= (foreignHome ? HOME_MS : FOREIGN_MS);
    }

    private void tickInner() {
        if (!running) return;
        Spots.Spot spot = spots.get(step);
        Snap snap = snapshot();

        // 1. Wait until the screen we opened is really showing: a new screen
        //    must have appeared since we opened it (so the previous spot's
        //    page doesn't count). Settings often hands off to another app
        //    (System Update opens a Play services page); which apps count is
        //    checked below (the route's app or one of Google's update apps).
        if (!opened) {
            String fg = lastScreen == null ? null : lastScreen.substring(0, lastScreen.indexOf('/'));
            // Some screens don't announce themselves (reopening an app that's
            // already in front, or some Android 17 pages); then a page that
            // changed since we opened it counts.
            if (fg == null && tries >= 2 && !snap.sig.isEmpty() && !snap.sig.equals(preLaunchSig)) {
                String active = activePackage();
                boolean plausible = expectPkg.isEmpty()
                        ? active != null && !active.equals(prevPkg)
                        : expectPkg.equals(active);
                if (active != null && !active.equals(getPackageName()) && plausible) {
                    fg = active;
                    lastScreen = active + "/?";
                }
            }
            // Another app's screen flashed up and closed again: the last screen seen
            // still names it, but the app in front now is the one the route opened.
            // Only once the page has changed since the launch, so the previous spot's
            // page in the same app is never taken for this one.
            if (fg != null && !fg.equals(expectPkg) && !HANDOFF_PKGS.contains(fg) && tries >= 2
                    && !snap.sig.isEmpty() && !snap.sig.equals(preLaunchSig)) {
                String active = activePackage();
                if (active != null && (active.equals(expectPkg) || HANDOFF_PKGS.contains(active))) {
                    log("passed over " + fg + ": " + active + " is in front");
                    fg = active;
                    lastScreen = active + "/?";
                }
            }
            // The first screen must be the app the route opens or one of Google's update
            // apps: anything else (a call screen, an app that popped up) is waited out.
            if (fg != null && (fg.equals(expectPkg) || HANDOFF_PKGS.contains(fg))) {
                opened = true;
                openedAt = System.currentTimeMillis();
                startScreen = lastScreen;
                spotPkgs.add(fg);
                if (expectPkg != null && !expectPkg.isEmpty()) spotPkgs.add(expectPkg);
                log("on screen: " + lastScreen
                        + (expectPkg.isEmpty() || expectPkg.equals(fg) ? "" : " (handed off from " + expectPkg + ")"));
                tries = 0;
            } else if (++tries < OPEN_TRIES) {
                handler.postDelayed(this::tick, POLL_MS);
                return;
            } else {
                log("DID NOT OPEN (last screen " + lastScreen + ")");
                if (detailMode) {
                    detailDone(spot, false);
                    return;
                }
                if (direct && directLearned) Spots.forgetDirect(this, spot);
                retryOrFail(spot, "didn't open");
                return;
            }
        }

        // Play with no Google account shows a sign-in page; its buttons aren't
        // the update pages' buttons, so nothing there may be pressed. Checked on
        // every look, since its "Sign in" button can show up after the page does;
        // a signed-in Play never shows that button, so it is never stopped here.
        if (((startScreen != null && startScreen.contains("/com.google.android.finsky.unauthenticated."))
                || (lastScreen != null && lastScreen.contains("/com.google.android.finsky.unauthenticated."))
                || (playSignedOut && spotPkgs.contains("com.android.vending")))
                && showsSignIn(snap)) {
            playSignedOut = true;
            log("Play isn't signed in to a Google account");
            fail(spot, "not signed in");
            return;
        }

        // Never read or press in an app this spot didn't open (the user went
        // Home, say): wait a moment, then leave it to them.
        if (!inSpotApp(spot)) {
            if (foreignTooLong()) {
                log("another app stayed in front");
                fail(spot, "left the screen");
            } else {
                handler.postDelayed(this::tick, POLL_MS);
            }
            return;
        }

        // A component's Play page has loaded once the System services list is
        // gone and the page shows both the component's name and a details
        // button (Play swaps pages in place, so the list can linger a moment).
        if (detailMode && !detailLoaded && !installStarted) {
            // The services list still showing means we're reading the old page
            // (its names include this component's, so the name alone proves nothing).
            boolean oldPage = findText(snap, spot.pendingText) != null;
            AccessibilityNodeInfo marker = find(snap, new Spots.Tap(DETAIL_MARKERS.toArray(new String[0])));
            // Its own name proves the page is this component's, not the last one's.
            boolean named = detailName == null
                    || findText(snap, java.util.Collections.singletonList(detailName)) != null;
            if (oldPage || marker == null || !named) {
                if (++tries < DETAIL_TRIES) {
                    handler.postDelayed(this::tick, POLL_MS);
                } else {
                    log("its Play page didn't load");
                    log("texts: " + snap.texts());
                    detailDone(spot, false);
                }
                return;
            }
            detailLoaded = true;
            tries = 0;
            log("its Play page: " + snap.texts());
        }

        // A row tap is only a shortcut: once on the screen with the check
        // button, stop there and leave the check to the user.
        if (single && tapIndex >= checkIndex(spot)) {
            // Give the page a moment to show the check button, but never press it.
            AccessibilityNodeInfo check = find(snap, spot.taps.get(checkIndex(spot)));
            if (check == null && ++tries < OPEN_TRIES) {
                handler.postDelayed(this::tick, POLL_MS);
                return;
            }
            String screen = lastScreen;
            if (check != null && !direct && startScreen != null && screen != null
                    && !screen.equals(startScreen) && !screen.endsWith("/?")) {
                Spots.learnDirect(this, spot, screen);   // only a screen that shows the button
            }
            if (check == null && direct && directLearned) Spots.forgetDirect(this, spot);
            log("-> opened (no check pressed)" + (check == null ? ", check button not seen" : ""));
            finish(true);
            return;
        }

        // 2. On the check screen (earlier pages could mention anything):
        //    a check already running is waited out, an update waiting for the
        //    user needs them, and anything else under way counts as done.
        if (tapIndex >= checkIndex(spot) && !awaited) {
            String checking = findText(snap, CHECKING);
            if (checking != null) {
                log("sees \"" + checking + "\": waiting for it");
                awaitResult(spot);
                return;
            }
            if (pressInstall(snap, spot)) return;
            // Components listed under "Available updates" come before a leftover
            // button decides anything: a dead button mustn't hide the list (D9).
            if (!detailMode && (listedSweep
                    || (!listedChecked && findText(snap, spot.pendingText) != null))) {
                if (!listedSweep) {
                    listedChecked = true;
                    listedSweep = true;
                    listedNames.clear();
                    listedScrolls = 0;
                }
                boolean[] end = new boolean[1];
                for (String name : listedUnder(snap, spot.pendingText, spot, listedScrolls > 0, end)) {
                    if (!listedNames.contains(name)) listedNames.add(name);
                }
                // The list may go on below the screen: scroll and gather the rest (D6).
                if (!end[0] && listedScrolls < MAX_LISTED_SCROLLS) {
                    AccessibilityNodeInfo list = mainList(snap);
                    if (list != null && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                        listedScrolls++;
                        forgetPressedPositions();
                        resetTap();
                        handler.postDelayed(this::tick, SETTLE_MS);
                        return;
                    }
                }
                listedSweep = false;
                java.util.Map<String, String> labels = componentLabels();
                for (String name : listedNames) {
                    if (pressedRow(name)) {
                        log("listed under \"Available updates\": " + name + " (its Update was just pressed)");
                        continue;
                    }
                    String pkg = labels.get(clean(name));
                    if (pkg != null && !installed(pkg)) pkg = null;
                    if (pkg == null && Edition.unmatchedNeedsUser(BuildConfig.PLAY)) detailUnmatched = true;
                    if (pkg != null && !detailQueue.contains(pkg) && detailQueue.size() < MAX_DETAILS) {
                        detailQueue.add(pkg);
                        detailNames.put(pkg, name);
                    }
                    log("listed under \"Available updates\": " + name + (pkg == null ? " (no matching component)" : " = " + pkg));
                }
                if (detailQueue.isEmpty()) log("texts: " + snap.texts());
                if (!detailQueue.isEmpty()) {
                    detailStarted = installStarted;  // buttons already pressed on this page
                    startDetails(spot);
                    return;
                }
                if (detailUnmatched) {
                    fail(spot, "component not recognized");
                    return;
                }
                if (installStarted) {
                    succeed(spot);
                    return;
                }
                AccessibilityNodeInfo waiting = pendingButton(snap, spot);
                if (waiting != null) {
                    waitingFor(spot, waiting, "sees");
                    return;
                }
                log("no Play page to update these from: Play installs them in the background");
                fail(spot, "background");
                return;
            }
            AccessibilityNodeInfo waiting = pendingButton(snap, spot);
            if (waiting != null) {
                waitingFor(spot, waiting, "sees");
                return;
            }
            String busy = findText(snap, spot.busy);
            if (busy != null) {
                if (detailMode) detailBusy = true;
                if (isInstalling(busy)) installStarted = true;
                log("sees \"" + busy + "\": already under way (an update or check was already running)");
                succeed(spot);
                return;
            }
        }

        if (tapIndex >= spot.taps.size()) {
            succeed(spot);
            return;
        }
        Spots.Tap tap = spot.taps.get(tapIndex);
        boolean last = tapIndex == spot.taps.size() - 1;

        // 3. Optional steps whose later button is already on screen aren't needed:
        //    we're already where they would have taken us. Look ahead through the
        //    run of optional steps up to the next required one.
        if (tap.optional && !last) {
            for (int j = tapIndex + 1; j < spot.taps.size(); j++) {
                Spots.Tap later = spot.taps.get(j);
                AccessibilityNodeInfo ahead = find(snap, later);
                if (ahead != null && nearClickable(ahead)) {
                    log("skipped \"" + tap.labels.get(0) + "\": \""
                            + (later.partial ? later.labels.get(0) : label(ahead)) + "\" is already showing");
                    tapIndex = j;
                    resetTap();
                    handler.post(this::tick);
                    return;
                }
                if (!later.optional) break;
            }
        }

        // Find and press this step's button.
        AccessibilityNodeInfo node = find(snap, tap);
        if (node != null) {
            AccessibilityNodeInfo target = clickTarget(node);
            String label = label(node);
            if (target != null && !target.isEnabled()) {
                // Give it a moment: buttons are often greyed out while a page loads.
                if (++disabledPolls < 3) {
                    handler.postDelayed(this::tick, POLL_MS);
                    return;
                }
                if (tapIndex >= checkIndex(spot)) {
                    log("\"" + label + "\" stays greyed out: a check is already running");
                    awaitResult(spot);
                } else {
                    log("\"" + label + "\" is greyed out");
                    fail(spot, "button greyed out");
                }
                return;
            }
            disabledPolls = 0;
            if (press(node, target)) {
                // A partial match (the account button) holds the user's name and email: log the step's own label.
                log("pressed \"" + (tap.partial ? tap.labels.get(0) : label) + "\"");
                if (isUpdateAll(label)) {
                    installStarted = true;
                    if (tapIndex >= checkIndex(spot)) {
                        // "Update all" was the check step: its updates are started, nothing to wait for.
                        succeed(spot);
                        return;
                    }
                }
                if (tapIndex == checkIndex(spot) && !awaited) {
                    pressedScreen = lastScreen;
                    checkPressed = true;
                    awaitResult(spot);
                    return;
                }
                if (last) {
                    succeed(spot);
                    return;
                }
                tapIndex++;
                resetTap();
                handler.postDelayed(this::tick, SETTLE_MS);
                return;
            }
            log("couldn't press \"" + label + "\"");
        }

        // 4. Not there (yet): wait for the page to settle, then scroll, then try a "via" button.
        if (snap.sig.equals(lastSig)) stableTicks++; else stableTicks = 0;
        lastSig = snap.sig;
        tries++;
        int limit = detailMode ? DETAIL_TRIES
                : directLearned ? DIRECT_TRIES
                : tap.waitTries > 0 ? tap.waitTries
                : tap.optional ? OPTIONAL_TRIES : REQUIRED_TRIES;
        boolean scrolling = !directLearned && !detailMode && !tap.optional && stableTicks >= 2 && scrollStep();
        if (scrolling) stableTicks = 0;
        // Pages that rarely have a button (System Services): a settled "up to date" is enough.
        //    Give a page that shows cached status a moment to refresh first.
        if (spot.idleEarly && !detailMode && tapIndex >= checkIndex(spot) && stableTicks >= 3
                && System.currentTimeMillis() - openedAt >= 4_000
                && pendingButton(snap, spot) == null) {
            String idle = findText(snap, spot.idle);
            if (idle != null) {
                log("sees \"" + idle + "\" and no button: up to date (scrolled " + scrolls
                        + " down, " + backScrolls + " up)");
                succeed(spot);
                return;
            }
        }
        if (tries < limit || scrolling) {
            handler.postDelayed(this::tick, POLL_MS);
            return;
        }

        if (tap.via != null && !triedVia) {
            AccessibilityNodeInfo v = find(snap, tap.via);
            if (v != null && press(v, clickTarget(v))) {
                log("pressed \"" + label(v) + "\" to look further");
                triedVia = true;
                tries = 0;
                scrolls = 0;
                scrollingBack = false;
                backScrolls = 0;
                handler.postDelayed(this::tick, SETTLE_MS);
                return;
            }
        }

        if (tap.optional) {
            log("skipped, not there: " + tap.labels.get(0));
            tapIndex++;
            resetTap();
            handler.post(this::tick);
            return;
        }

        // 5. No button: "up to date" counts now that we know there's nothing to press.
        if (last) {
            AccessibilityNodeInfo waiting = pendingButton(snap, spot);
            if (waiting != null) {
                waitingFor(spot, waiting, "sees");
                return;
            }
            String idle = detailMode ? null : findText(snap, spot.idle);
            if (idle != null) {
                log("sees \"" + idle + "\" and no button: up to date");
                succeed(spot);
                return;
            }
        }

        if (detailMode) {
            log(installStarted ? "update started on its Play page" : "no Update button on its Play page");
            if (!installStarted) log("texts: " + snap.texts());
            detailDone(spot, installStarted);
            return;
        }
        log("NOT FOUND: " + tap.labels);
        log("screen " + lastScreen);
        log("texts: " + snap.texts());
        if (snap.texts.isEmpty()) log("windows: " + windowList());
        if (direct && directLearned) {
            // The remembered screen didn't have the button: forget it, go the long way.
            Spots.forgetDirect(this, spot);
            direct = false;
            directLearned = false;
            routeIndex = 0;
            if (openNextRoute()) {
                startTaps();
                return;
            }
        }
        retryOrFail(spot, "button not found");
    }

    private void retryOrFail(Spots.Spot spot, String why) {
        direct = false;
        if (openNextRoute()) {
            startTaps();
        } else {
            fail(spot, why);
        }
    }

    // Texts a screen shows while its check is still running.
    private static final List<String> CHECKING = java.util.Arrays.asList(
            "Checking for", "Checking update", "Buscando actualizaci", "Comprobando actualizaci",
            "Comprobando si hay", "Verificando actualizaci");
    private static final long RESULT_MAX_MS = 90_000;
    private static final long RESULT_MIN_MS = 3_000;
    private static final long RESULT_QUIET_MS = 12_000;  // no sign of a check at all: give it this long
    private static final long RESULT_BUTTON_MS = 8_000;  // a button alone is weak evidence
    private boolean sawChecking;    // a "Checking…" text showed during this wait
    private String pressSig;        // the page when the wait started
    private long openedAt;          // when the spot's first screen appeared
    private long resultStart;
    private boolean awaited;        // this spot's check has been waited out
    private boolean checkPressed;   // UpDroid pressed this spot's check button itself
    private String awaitPkg;        // app showing the check
    private String pressedScreen;   // screen the check button was on

    /** The step that holds the check button: the last step that isn't optional. */
    private static int checkIndex(Spots.Spot spot) {
        for (int i = spot.taps.size() - 1; i >= 0; i--) {
            if (!spot.taps.get(i).optional) return i;
        }
        return spot.taps.size() - 1;
    }

    private static final int MAX_INSTALL_PRESSES = 10;
    private int installPresses;
    private boolean installStarted;  // UpDroid pressed an install button for this spot
    private boolean wifiNoted;
    private final java.util.Set<String> pressedInstalls = new java.util.HashSet<>();

    /** "Update all" style buttons start installs, even when they're the step UpDroid presses. */
    private static boolean isUpdateAll(String label) {
        String l = clean(label);
        return l.startsWith(clean("Update all")) || l.startsWith(clean("Actualizar todo"));
    }

    private boolean onMeteredNetwork() {
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        return cm != null && cm.isActiveNetworkMetered();
    }

    /**
     * An update is offered: press its install button (one per tick, so a page
     * with several "Update" buttons gets them all), then let the run go on.
     */
    private boolean pressInstall(Snap snap, Spots.Spot spot) {
        if (spot.install.isEmpty() || installPresses >= MAX_INSTALL_PRESSES) return false;
        // Each button once: a page with several "Update" buttons gets the next one each time.
        AccessibilityNodeInfo n = find(snap, new Spots.Tap(spot.install.toArray(new String[0])), pressedInstalls);
        if (n == null) return false;
        // Only buttons of the app showing the check, never another app's dialog or notification.
        String owner = awaitPkg != null ? awaitPkg : activePackage();
        if (owner != null && n.getPackageName() != null && !owner.contentEquals(n.getPackageName())) return false;
        AccessibilityNodeInfo target = clickTarget(n);
        if (target == null || !target.isEnabled()) return false;
        // System update labels are Pixel's: on other makers "Install now" can restart at once.
        if (spot.wifiOnly && !Maker.pressesSystemInstall(Phone.maker())) {
            if (!wifiNoted) log("update found; not a Pixel, so installing it is left to you");
            wifiNoted = true;
            return false;
        }
        if (spot.wifiOnly && onMeteredNetwork()) {
            if (!wifiNoted) log("update found, waiting for Wi-Fi to install it");
            wifiNoted = true;
            return false;
        }
        pressedInstalls.add(installKey(snap, n));
        if (!press(n, target)) return false;
        installPresses++;
        installStarted = true;
        log("pressed \"" + label(n) + "\" to install the update");
        if (awaited) {
            // Already waiting on this screen's check: keep waiting, now for the install to start.
            resultStart = System.currentTimeMillis();
            pressSig = snap.sig;
            handler.postDelayed(() -> awaitTick(spot), AFTER_CHECK_MS);
        } else {
            resetTap();
            handler.postDelayed(this::tick, AFTER_CHECK_MS);
        }
        return true;
    }

    private AccessibilityNodeInfo pendingButton(Snap snap, Spots.Spot spot) {
        // Install buttons UpDroid didn't (or couldn't) press still mean an update is waiting.
        // (Once UpDroid has started an install, a leftover install button is that install.)
        // On another maker's own page, only after UpDroid's check ran there: Samsung's
        // check is itself a "Download and install" row.
        List<String> labels = new java.util.ArrayList<>(spot.pending);
        if (!installStarted && Maker.installMeansWaiting(Phone.maker(), spot.makerPage, checkPressed)) {
            labels.addAll(spot.install);
        }
        if (labels.isEmpty()) return null;
        AccessibilityNodeInfo n = find(snap, new Spots.Tap(labels.toArray(new String[0])));
        return n != null && clickTarget(n) != null ? n : null;
    }

    /**
     * An update is waiting on a button UpDroid doesn't press: a restart
     * (never pressed) or an install it couldn't press (not on Wi-Fi, say).
     */
    private void waitingFor(Spots.Spot spot, AccessibilityNodeInfo button, String prefix) {
        String l = label(button);
        boolean restart = false;
        for (String p : spot.pending) if (clean(l).equals(clean(p))) restart = true;
        log(prefix + " an \"" + l + "\" button: " + (restart ? "a restart is waiting for you" : "an update is waiting for you"));
        fail(spot, restart ? "restart" : "update available");
    }

    /** A busy text that means an update is downloading or installing, not a check running. */
    private static boolean isInstalling(String busy) {
        return !findText(busy, CHECKING);
    }

    /** Clickable itself or through its direct parent, and not a heading. */
    private static boolean nearClickable(AccessibilityNodeInfo n) {
        if (n.isHeading()) return false;
        if (n.isClickable()) return true;
        AccessibilityNodeInfo p = n.getParent();
        return p != null && p.isClickable();
    }

    /** Stay on the check screen until the check shows a result (or 90 s pass). */
    private void awaitResult(Spots.Spot spot) {
        awaited = true;
        resultStart = System.currentTimeMillis();
        awaitPkg = activePackage();
        sawChecking = false;
        pressSig = snapshot().sig;
        if (pressedScreen == null) pressedScreen = lastScreen;
        if (overlay != null) overlay.show((step + 1) + "/" + spots.size(),
                getString(spot.titleRes) + " · " + getString(R.string.waiting),
                getString(R.string.progress_spoken, step + 1, spots.size(), getString(spot.titleRes)));
        handler.postDelayed(() -> awaitTick(spot), AFTER_CHECK_MS);
    }

    private void awaitTick(Spots.Spot spot) {
        if (!running || step >= spots.size() || spots.get(step) != spot) return;
        try {
            long elapsed = System.currentTimeMillis() - resultStart;
            if (!inSpotApp(spot)) {
                // Another app is in front: read nothing from it, keep waiting (the cap still applies).
                if (elapsed > RESULT_MAX_MS || foreignTooLong()) {
                    log("another app stayed in front while waiting");
                    fail(spot, "left the screen");
                    return;
                }
                handler.postDelayed(() -> awaitTick(spot), POLL_MS * 2);
                return;
            }
            Snap snap = snapshot();
            boolean checking = findText(snap, CHECKING) != null;
            if (checking) sawChecking = true;
            // "Up to date" and the check button are usually on screen before the press too,
            // so they only mean "finished" once the page showed a check or changed.
            boolean progressed = sawChecking || !snap.sig.equals(pressSig) || elapsed >= RESULT_QUIET_MS;
            if (!checking && elapsed >= RESULT_MIN_MS) {
                if (pressInstall(snap, spot)) return;
                AccessibilityNodeInfo waiting = pendingButton(snap, spot);
                if (waiting != null) {
                    waitingFor(spot, waiting, "check finished:");
                    return;
                }
                String result = findText(snap, spot.busy);
                if (result == null && progressed) {
                    result = findText(snap, spot.idle);
                    if (result != null) {
                        // Up to date: nothing left for later steps (like "Update all") to do.
                        // Play Store's "A new version ... will be installed" means it's updating.
                        if (clean(result).startsWith(clean("A new version"))) installStarted = true;
                        log("check finished: \"" + result + "\"");
                        succeed(spot, 300);
                        return;
                    }
                }
                if (result == null && progressed && elapsed >= RESULT_BUTTON_MS) {
                    // The check button is usable again, or the next step's button showed up.
                    for (int j = checkIndex(spot); j < spot.taps.size() && result == null; j++) {
                        AccessibilityNodeInfo b = find(snap, spot.taps.get(j));
                        AccessibilityNodeInfo t = b == null ? null : clickTarget(b);
                        if (t != null && t.isEnabled()) result = label(b);
                    }
                    if (result != null && !Maker.trustsButtonResult(Phone.maker(), spot.makerPage)) {
                        // On another maker's page that's no proof of "up to date": an update may be waiting.
                        log("check finished, but this phone's result isn't one UpDroid knows");
                        fail(spot, "result unknown");
                        return;
                    }
                }
                if (result != null) {
                    log("check finished: \"" + result + "\"");
                    afterCheck(spot, true);
                    return;
                }
            }
            if (elapsed > RESULT_MAX_MS) {
                log("no result after " + RESULT_MAX_MS / 1000 + " s, moving on");
                afterCheck(spot, false);
                return;
            }
            handler.postDelayed(() -> awaitTick(spot), POLL_MS * 2);
        } catch (RuntimeException e) {
            log("ERROR " + e + " while waiting for the result");
            afterCheck(spot, false);
        }
    }

    /**
     * Go on to any steps after the check (App Updates' "Update all"), or finish the spot.
     * Without a result (the wait timed out or failed), the spot isn't checked:
     * unless an install was started, it needs the user.
     */
    private void afterCheck(Spots.Spot spot, boolean gotResult) {
        String busy = null;
        try {
            busy = findText(snapshot(), spot.busy);
        } catch (RuntimeException ignored) {
        }
        if (busy != null) {
            if (isInstalling(busy)) installStarted = true;
            log("sees \"" + busy + "\": under way");
            succeed(spot, 300);
        } else if (!gotResult && !installStarted) {
            fail(spot, "no result");
        } else if (tapIndex < spot.taps.size() - 1) {
            tapIndex++;
            resetTap();
            handler.postDelayed(this::tick, POLL_MS);
        } else {
            succeed(spot, 300);
        }
    }

    private void succeed(Spots.Spot spot) {
        succeed(spot, AFTER_CHECK_MS);
    }

    private void succeed(Spots.Spot spot, long delay) {
        if (detailMode) {
            // A component's page counts as started only if UpDroid pressed Update
            // or the page itself shows the update under way.
            detailDone(spot, installStarted || detailBusy);
            return;
        }
        // Remember the screen we ended on if we had to tap our way there.
        String screen = pressedScreen != null ? pressedScreen : lastScreen;
        if (!direct && startScreen != null && screen != null
                && !screen.equals(startScreen) && !screen.endsWith("/?")) {
            Spots.learnDirect(this, spot, screen);
        }
        record(spot, true, installStarted ? "updating" : null);
        if (installStarted) log("-> update started");
        handler.postDelayed(this::nextStep, delay);
    }

    private void fail(Spots.Spot spot, String why) {
        if (single) {
            // A row tap that couldn't get there: open the closest page and say how to go on.
            log("-> couldn't get there (" + why + ")");
            finish(false, false);
            for (Spots.Route r : spot.routes) {
                if (!r.usable()) continue;
                try {
                    startActivity(new Intent(r.intent).addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                    break;
                } catch (ActivityNotFoundException | SecurityException ignored) {
                }
            }
            android.widget.Toast.makeText(this, getString("not signed in".equals(why) ? R.string.sign_in_to_play : spot.hint()),
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (detailMode) {
            detailDone(spot, false);
            return;
        }
        log("background".equals(why) ? "-> Play is updating it in the background" : "-> needs you (" + why + ")");
        record(spot, false, why);
        handler.postDelayed(this::nextStep, 300);
    }

    // ------------------------------------------------------------------
    // Components listed under "Available updates" without a button: open
    // each one's Play page and press Update there.
    // ------------------------------------------------------------------

    private final List<String> detailQueue = new ArrayList<>();
    private boolean detailMode;     // working through detailQueue
    /** Buttons only a Play details page shows: until one is there, the page hasn't loaded. */
    private static final List<String> DETAIL_MARKERS = java.util.Arrays.asList(
            "Update", "Uninstall", "Remove updates", "Open", "Install", "Enable", "Cancel",
            "Actualizar", "Desinstalar", "Quitar actualizaciones", "Abrir", "Instalar", "Habilitar", "Cancelar");
    private boolean detailBusy;     // this component's page showed its update under way
    private boolean detailLoaded;   // this component's page has shown its name and a details button
    private String detailName;      // the component's name, the title of its page
    private final java.util.Map<String, String> detailNames = new java.util.HashMap<>();  // package -> name
    private boolean detailStarted;  // at least one of them started updating
    private boolean detailMissed;   // at least one couldn't be started
    private boolean detailUnmatched; // at least one is unknown to the Play version: the user's turn

    private static final int MAX_DETAILS = 5;
    private boolean listedChecked;  // this spot's "Available updates" list was handled
    private boolean listedSweep;    // gathering that list's names, scrolling down through it
    private int listedScrolls;
    private final List<String> listedNames = new ArrayList<>();
    private static final int MAX_LISTED_SCROLLS = 3;

    /**
     * Names placed on screen below "Available updates" and above "Up to date"
     * (Play lists both headings before the items in the tree, so this goes by
     * position), skipping items that have their own install button. Texts that
     * hold several lines (Compose merges a card's texts) are split up; only names
     * that match a component are used. After scrolling, the heading may be gone above: then
     * {@code continued} takes the list from its top edge. {@code end[0]} says
     * whether "Up to date" (the list's end) showed below.
     */
    private List<String> listedUnder(Snap snap, List<String> headings, Spots.Spot spot,
                                     boolean continued, boolean[] end) {
        List<String> out = new ArrayList<>();
        AccessibilityNodeInfo list = mainList(snap);
        android.graphics.Rect area = list != null ? rectOf(list) : null;
        AccessibilityNodeInfo heading = null;
        int top = Integer.MIN_VALUE;
        for (AccessibilityNodeInfo n : snap.texts) {
            String rest = afterHeading(label(n).trim(), headings);
            if (rest == null) continue;
            heading = n;
            top = rectOf(n).bottom;
            addParts(out, rest);   // "Available updates\nAndroid System WebView"
            break;
        }
        boolean fromEdge = false;
        if (heading == null) {
            if (!continued || area == null) return out;
            // Pick up below the last name already gathered; if none shows, from the
            // list's top edge, but only when "Up to date" shows below (checked next).
            top = area.top;
            fromEdge = true;
            for (AccessibilityNodeInfo n : snap.texts) {
                if (!listedNames.contains(label(n).trim())) continue;
                int b = rectOf(n).bottom;
                if (fromEdge || b > top) top = b;
                fromEdge = false;
            }
        }
        int bottom = Integer.MAX_VALUE;
        for (AccessibilityNodeInfo n : snap.texts) {
            if (n.equals(heading)) continue;
            android.graphics.Rect r = rectOf(n);
            if (r.top >= top && r.top < bottom && findText(label(n).trim(), spotIdleHeadings)) bottom = r.top;
        }
        end[0] = bottom != Integer.MAX_VALUE;
        if (fromEdge && !end[0]) {
            // Neither a gathered name nor the list's end shows: we can't tell what's
            // available from what's up to date, so stop here.
            end[0] = true;
            return out;
        }
        AccessibilityNodeInfo headingRow = heading == null ? null : rowOf(heading);
        for (AccessibilityNodeInfo n : snap.texts) {
            if (n.equals(heading)) continue;
            String t = label(n).trim();
            if (t.isEmpty()) continue;
            android.graphics.Rect r = rectOf(n);
            int mid = r.centerY();
            if (mid < top || mid >= bottom) continue;
            if (area != null && !area.contains(r.centerX(), mid)) continue;   // not in the list
            if (isInstallLabel(t, spot) || findText(t, spotIdleHeadings)) continue;
            AccessibilityNodeInfo row = rowOf(n);
            if (!row.equals(headingRow) && !row.equals(n) && rowHasInstall(row, spot)) continue;
            if (installBeside(snap, n, spot)) continue;   // its row has its own button (P2, D10)
            addParts(out, t);
        }
        return out;
    }

    /** An install button on the same line as {@code n} (its row's own button, even in a one-card list). */
    private boolean installBeside(Snap snap, AccessibilityNodeInfo n, Spots.Spot spot) {
        android.graphics.Rect r = rectOf(n);
        for (AccessibilityNodeInfo b : snap.texts) {
            if (b.equals(n) || !isInstallLabel(label(b).trim(), spot) || clickTarget(b) == null) continue;
            android.graphics.Rect br = rectOf(b);
            if (br.top < r.bottom && br.bottom > r.top) return true;
        }
        return false;
    }

    /**
     * What identifies a pressed install button: the name on its line when there
     * is one (stable when the list scrolls or re-lays out), else its position.
     */
    private String installKey(Snap snap, AccessibilityNodeInfo b) {
        android.graphics.Rect br = rectOf(b);
        String bl = label(b).trim();
        for (AccessibilityNodeInfo n : snap.texts) {
            if (n.equals(b)) continue;
            String t = label(n).trim();
            if (t.isEmpty() || t.equals(bl)) continue;
            android.graphics.Rect r = rectOf(n);
            if (r.top < br.bottom && r.bottom > br.top && r.right <= br.left) return "row:" + clean(t) + "/" + clean(bl);
        }
        return bounds(b);
    }

    /** UpDroid pressed the install button on {@code name}'s line this run. */
    private boolean pressedRow(String name) {
        String prefix = "row:" + clean(name) + "/";
        for (String k : pressedInstalls) if (k.startsWith(prefix)) return true;
        return false;
    }

    /** After a scroll, positions mean nothing; names still do. */
    private void forgetPressedPositions() {
        pressedInstalls.removeIf(k -> !k.startsWith("row:"));
    }

    private static android.graphics.Rect rectOf(AccessibilityNodeInfo n) {
        android.graphics.Rect r = new android.graphics.Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    private static String afterHeading(String t, List<String> headings) {
        return Text.afterHeading(t, headings);
    }

    private static void addParts(List<String> out, String text) {
        Text.addParts(out, text);
    }

    /**
     * The list item holding {@code n}: its ancestor just below the scrolling
     * list (or collection). A text sitting straight in the list is its own row.
     */
    private static AccessibilityNodeInfo rowOf(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        for (int depth = 0; depth < 8; depth++) {
            AccessibilityNodeInfo p = cur.getParent();
            if (p == null) break;   // no list above it
            if (p.isScrollable() || p.getCollectionInfo() != null) return cur;
            cur = p;
        }
        AccessibilityNodeInfo p = n.getParent();
        return p != null ? p : n;
    }

    /** A button label UpDroid presses to install, matched exactly ("Updated" isn't "Update"). */
    private static boolean isInstallLabel(String t, Spots.Spot spot) {
        return Text.isExactly(t, spot.install);
    }

    private static boolean rowHasInstall(AccessibilityNodeInfo row, Spots.Spot spot) {
        for (int i = 0; i < row.getChildCount(); i++) {
            AccessibilityNodeInfo c = row.getChild(i);
            if (c == null) continue;
            CharSequence t = c.getText() != null ? c.getText() : c.getContentDescription();
            if (t != null && isInstallLabel(t.toString().trim(), spot)) return true;
            if (rowHasInstall(c, spot)) return true;
        }
        return false;
    }

    private static final List<String> spotIdleHeadings = java.util.Arrays.asList(
            "Up to date", "Actualizado", "Actualizados");

    private static boolean findText(String text, List<String> wanted) {
        return Text.startsWithAny(text, wanted);
    }

    /** Components Play updates as system services, by name on screen. */
    private static final String[][] KNOWN_COMPONENTS = {
            {"Android System WebView", "com.google.android.webview"},
            {"Google Chrome", "com.android.chrome"},
            {"Trichrome Library", "com.google.android.trichromelibrary"},
            {"Google Play services", "com.google.android.gms"},
            {"Servicios de Google Play", "com.google.android.gms"},
            {"Android System Key Verifier", "com.google.android.contactkeys"},
    };

    /**
     * Name on screen → package, built once per list: known components first,
     * then system apps only (a user app is never a system service).
     */
    private java.util.Map<String, String> componentLabels() {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        android.content.pm.PackageManager pm = getPackageManager();
        try {
            for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
                boolean system = (ai.flags & (android.content.pm.ApplicationInfo.FLAG_SYSTEM
                        | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                if (!system) continue;   // system services are system apps; never a user app
                CharSequence l = pm.getApplicationLabel(ai);
                if (l == null) continue;
                String key = clean(l.toString());
                map.putIfAbsent(key, ai.packageName);
            }
        } catch (RuntimeException ignored) {
        }
        for (String[] k : KNOWN_COMPONENTS) map.put(clean(k[0]), k[1]);
        return map;
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void startDetails(Spots.Spot spot) {
        // Close the System services list first: Play sends a component's details
        // link on to System services, and a list that's still open just shows
        // itself again instead of the component's page.
        closeServicesList(spot, 0);
    }

    private void closeServicesList(Spots.Spot spot, int backs) {
        try {
            closeServicesListInner(spot, backs);
        } catch (RuntimeException e) {
            logError(e);
            if (running) fail(spot, "error");
        }
    }

    private void closeServicesListInner(Spots.Spot spot, int backs) {
        if (!running) return;
        Snap snap = snapshot();
        // The list, or the last component's page (Play would reuse it), is still open.
        boolean listOpen = findText(snap, spot.pendingText) != null
                || (detailStarted || detailMissed)
                    && Spots.PLAY_STORE.equals(activePackage())
                    && find(snap, new Spots.Tap(DETAIL_MARKERS.toArray(new String[0]))) != null;
        if (listOpen && backs < 3) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            handler.postDelayed(() -> closeServicesList(spot, backs + 1), 700);
            return;
        }
        if (listOpen) log("System services stays open");
        openDetails(spot);
    }

    private void openDetails(Spots.Spot spot) {
        if (!running) return;
        String pkg = detailQueue.remove(0);
        detailName = detailNames.get(pkg);
        detailMode = true;
        detailBusy = false;
        detailLoaded = false;
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + pkg))
                .setPackage(Spots.PLAY_STORE);
        if (!launch(i, "Play page for " + pkg)) {
            detailDone(spot, false);
            return;
        }
        direct = true;          // land on the page with the button; nothing to learn
        directLearned = false;
        startTaps();
    }

    private void detailDone(Spots.Spot spot, boolean started) {
        if (started) detailStarted = true; else detailMissed = true;
        if (!detailQueue.isEmpty()) {
            handler.postDelayed(() -> startDetails(spot), 300);
            return;
        }
        detailMode = false;
        if (detailUnmatched) {
            fail(spot, "component not recognized");
            return;
        }
        if (detailMissed) {
            log("-> Play is updating " + (detailStarted ? "the rest" : "it") + " in the background");
            record(spot, false, "background");
        } else {
            log("-> update started");
            record(spot, true, "updating");
        }
        handler.postDelayed(this::nextStep, 300);
    }

    private void finish(boolean completed) {
        finish(completed, true);
    }

    private void finish(boolean completed, boolean goBack) {
        boolean wasRunning = running;
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (overlay != null) overlay.hide();
        listen(false);
        if (!wasRunning) return;
        log("");
        log((completed ? "done" : "stopped") + " in " + (System.currentTimeMillis() - runStart) / 1000 + " s");
        if (single) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString("report.row", report.toString()).apply();
        } else {
            lastEnd = completed;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putLong("run.time", System.currentTimeMillis())
                    .putString("report", report.toString()).apply();
        }
        if (single && completed) return; // stay on the screen the row opened
        if (!goBack) return;
        Intent back = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(back);
    }

    private void record(Spots.Spot spot, boolean ok, String why) {
        if (single) return;   // a row tap opens a screen; only Check All sets statuses
        SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        e.putLong(spot.id + ".time", System.currentTimeMillis());
        e.putBoolean(spot.id + ".ok", ok);
        if (why == null) e.remove(spot.id + ".why"); else e.putString(spot.id + ".why", why);
        e.apply();
    }

    // ------------------------------------------------------------------
    // Reading the screen
    // ------------------------------------------------------------------

    /** Root of every app window on screen except UpDroid's own. */
    private List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        // Every window except the keyboard, our own overlay and UpDroid's own
        // screen. Menus and bottom sheets (Play Store's account menu) can be
        // separate windows of other types.
        for (AccessibilityWindowInfo w : getWindows()) {
            int type = w.getType();
            if (type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
                    || type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && !isOurs(r) && !isSystemUi(r) && !isLauncher(r)) out.add(r);
        }
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null && !isOurs(active) && !isSystemUi(active) && !isLauncher(active)
                && !out.contains(active)) out.add(active);
        for (AccessibilityNodeInfo r : out) r.refresh();
        return out;
    }

    /** Every window on screen, for the report when nothing could be read. */
    private String windowList() {
        StringBuilder sb = new StringBuilder();
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            sb.append("[type ").append(w.getType())
                    .append(w.isActive() ? " active" : "")
                    .append(" ").append(r == null ? "no root" : r.getPackageName() + " " + r.getChildCount() + " children")
                    .append("] ");
        }
        return sb.toString();
    }

    /** Package of the app window in front. */
    private String activePackage() {
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || !w.isActive()) continue;
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && r.getPackageName() != null) return r.getPackageName().toString();
        }
        return null;
    }

    private String homePackage() {
        ResolveInfo ri = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
        return ri == null || ri.activityInfo == null ? "" : ri.activityInfo.packageName;
    }

    /**
     * The home screen and the app that draws the taskbar and Recents (Pixel
     * Launcher, even when another home app is set). Its icons, such as a
     * pinned Settings on a tablet's taskbar, are never pressed.
     */
    private boolean isLauncher(AccessibilityNodeInfo n) {
        CharSequence pkg = n.getPackageName();
        return pkg != null && isLauncher(pkg);
    }

    private boolean isLauncher(CharSequence pkg) {
        if (recentsPkg == null) recentsPkg = recentsPackage();
        return (homePkg != null && !homePkg.isEmpty() && homePkg.contentEquals(pkg))
                || recentsPkg.contentEquals(pkg)
                || "com.google.android.apps.nexuslauncher".contentEquals(pkg);
    }

    private String recentsPkg;

    private static String recentsPackage() {
        try {
            android.content.res.Resources sys = android.content.res.Resources.getSystem();
            int id = sys.getIdentifier("config_recentsComponentName", "string", "android");
            String c = id == 0 ? null : sys.getString(id);
            if (c != null && c.contains("/")) return c.substring(0, c.indexOf('/'));
        } catch (RuntimeException ignored) {
            // fall through
        }
        return "com.google.android.apps.nexuslauncher";
    }

    private static boolean isSystemUi(AccessibilityNodeInfo n) {
        CharSequence pkg = n.getPackageName();
        return pkg != null && "com.android.systemui".contentEquals(pkg);
    }

    private boolean isOurs(AccessibilityNodeInfo n) {
        CharSequence pkg = n.getPackageName();
        return pkg != null && getPackageName().contentEquals(pkg);
    }

    /** Play's account button: its label goes on with the user's name and email. */
    private static final List<String> ACCOUNT_LABELS = java.util.Arrays.asList(
            "Signed in as", "Sesión iniciada como");

    /** Everything visible on screen, read once per tick. */
    private static final class Snap {
        final List<AccessibilityNodeInfo> texts = new ArrayList<>();   // visible nodes with text
        final List<AccessibilityNodeInfo> lists = new ArrayList<>();   // visible scrollable nodes
        final List<Integer> listWindow = new ArrayList<>();             // which window each is in (0 = top)
        String sig = "";

        /**
         * The buttons on screen, for the report. Plain text is left out (it can be
         * anything the user has on screen), and nothing is listed while account
         * details are on screen (Play's account button or menu).
         */
        String texts() {
            // Play's account menu puts the name and the email in separate texts of one
            // row, so while anything account-like is on screen, list no labels at all.
            for (AccessibilityNodeInfo n : texts) {
                String l = label(n);
                if (l.contains("@") || findText(l, ACCOUNT_LABELS)) {
                    return "(account details on screen; labels hidden)";
                }
            }
            StringBuilder sb = new StringBuilder();
            for (AccessibilityNodeInfo n : texts) {
                if (sb.length() > 1500) break;
                if (clickTarget(n) == null || n.isHeading()) continue;
                sb.append('[').append(label(n).replace('\n', ' ')).append("] ");
            }
            return sb.toString();
        }
    }

    /**
     * Walks the screen once. (findAccessibilityNodeInfosByText would be
     * cheaper, but Compose screens like the Play Store don't support it.)
     */
    private Snap snapshot() {
        Snap snap = new Snap();
        StringBuilder sig = new StringBuilder();
        int window = -1;
        for (AccessibilityNodeInfo root : roots()) {
            window++;
            ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
            queue.add(root);
            int seen = 0;
            while (!queue.isEmpty() && seen++ < 2500) {
                AccessibilityNodeInfo n = queue.poll();
                if (n == null) continue;
                if (n.isVisibleToUser()) {
                    CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
                    if (t != null && t.length() > 0) {
                        snap.texts.add(n);
                        sig.append(t).append('|');
                    }
                    if (n.isScrollable()) {
                        snap.lists.add(n);
                        snap.listWindow.add(window);
                    }
                }
                for (int i = 0; i < n.getChildCount(); i++) {
                    AccessibilityNodeInfo c = n.getChild(i);   // null when the child just went away
                    if (c != null) queue.add(c);
                }
            }
        }
        snap.sig = sig.toString();
        return snap;
    }

    /**
     * Best visible node matching the tap's labels, in label order. Buttons
     * (clickable, not headings) win over plain text such as page titles.
     */
    private AccessibilityNodeInfo find(Snap snap, Spots.Tap tap) {
        return find(snap, tap, null);
    }

    /** Like find(), skipping nodes whose {@link #installKey} is in {@code skip}. */
    private AccessibilityNodeInfo find(Snap snap, Spots.Tap tap, java.util.Set<String> skip) {
        for (String label : tap.labels) {
            AccessibilityNodeInfo plain = null;
            for (AccessibilityNodeInfo n : snap.texts) {
                if (!matches(n.getText(), label, tap.partial)
                        && !matches(n.getContentDescription(), label, tap.partial)) continue;
                if (skip != null && skip.contains(installKey(snap, n))) continue;
                if (!n.isHeading() && clickTarget(n) != null) return n;
                if (plain == null) plain = n;
            }
            if (plain != null) return plain;
        }
        return null;
    }

    private static String bounds(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r.toShortString();
    }

    /** A visible text starting with one of these, or null. */
    private static String findText(Snap snap, List<String> wanted) {
        for (String w : wanted) {
            String cw = clean(w);
            for (AccessibilityNodeInfo n : snap.texts) {
                String t = label(n);
                if (clean(t).startsWith(cw)) return t;
            }
        }
        return null;
    }

    private static boolean matches(CharSequence value, String label, boolean partial) {
        return value != null && Text.matches(value.toString(), label, partial);
    }

    /** Play's sign-in page: a "Sign in" button is on screen. */
    private static boolean showsSignIn(Snap snap) {
        for (AccessibilityNodeInfo n : snap.texts) {
            String l = clean(label(n));
            if (l.equals(clean("Sign in")) || l.equals(clean("Iniciar sesión"))) return true;
        }
        return false;
    }

    private static String clean(String s) {
        return Text.clean(s);
    }

    private static String label(AccessibilityNodeInfo n) {
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        return t == null ? "?" : t.toString();
    }

    /** The node itself or a clickable parent at most 3 levels up; null if none. */
    private static AccessibilityNodeInfo clickTarget(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo n = node;
        for (int up = 0; n != null && up <= 3; up++) {
            if (n.isClickable()) return n;
            n = n.getParent();
        }
        return null;
    }

    /** TalkBack, or anything else that turns single taps into "read this". */
    private boolean touchExploration() {
        android.view.accessibility.AccessibilityManager am =
                getSystemService(android.view.accessibility.AccessibilityManager.class);
        return am != null && am.isTouchExplorationEnabled();
    }

    /**
     * The smallest clickable item drawn around this text, in the same window:
     * some of Play's rows aren't a parent of their own text. Never a list or
     * anything taller than a row, nor anything under UpDroid's card.
     */
    private AccessibilityNodeInfo rowAround(AccessibilityNodeInfo text) {
        Rect at = new Rect();
        text.getBoundsInScreen(at);
        if (at.isEmpty() || overlay.covers(at.centerX(), at.centerY())) return null;
        AccessibilityNodeInfo top = text;
        for (AccessibilityNodeInfo p = text.getParent(); p != null; p = p.getParent()) top = p;
        float maxHeight = 120 * getResources().getDisplayMetrics().density;
        AccessibilityNodeInfo best = null;
        int bestArea = Integer.MAX_VALUE;
        Rect b = new Rect();
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(top);
        int seen = 0;
        while (!queue.isEmpty() && seen++ < 2500) {
            AccessibilityNodeInfo n = queue.poll();
            n.getBoundsInScreen(b);
            int area = b.width() * b.height();
            if (n.isClickable() && n.isEnabled() && n.isVisibleToUser() && !n.isScrollable()
                    && b.contains(at.centerX(), at.centerY()) && b.height() <= maxHeight && area < bestArea) {
                best = n;
                bestArea = area;
            }
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo c = n.getChild(i);   // null when the child just went away
                if (c != null) queue.add(c);
            }
        }
        return best;
    }

    private boolean press(AccessibilityNodeInfo node, AccessibilityNodeInfo target) {
        lastPressAt = System.currentTimeMillis();
        // With TalkBack on, a tap on the screen only reads the item aloud: press its row instead.
        if (target == null && touchExploration()) target = rowAround(node);
        if (target != null) return target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        // Nothing clickable nearby: tap the spot on screen instead.
        Rect b = new Rect();
        node.getBoundsInScreen(b);
        if (b.isEmpty() || overlay.covers(b.centerX(), b.centerY())) return false;
        Path p = new Path();
        p.moveTo(b.exactCenterX(), b.exactCenterY());
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60))
                .build();
        return dispatchGesture(g, null, null);
    }

    /**
     * Scrolls the page's main list: down until the end (or the budget),
     * then all the way back up, in case the button sat above where the page
     * opened. Returns false when there's nothing left to scroll.
     */
    private boolean scrollStep() {
        AccessibilityNodeInfo list = mainList(snapshot());
        if (list == null) return false;
        // Buttons move when the page scrolls: remembered positions no longer mean anything.
        forgetPressedPositions();
        if (!scrollingBack) {
            if (scrolls < MAX_SCROLLS && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                scrolls++;
                return true;
            }
            scrollingBack = true;
        }
        if (backScrolls < MAX_SCROLLS * 2 && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            backScrolls++;
            return true;
        }
        return false;
    }

    /**
     * The biggest visible list that scrolls up and down (not a carousel),
     * in the topmost window that has one, so a menu or sheet scrolls rather
     * than the page behind it.
     */
    private static AccessibilityNodeInfo mainList(Snap snap) {
        AccessibilityNodeInfo best = null;
        int bestArea = 0;
        int bestWindow = Integer.MAX_VALUE;
        Rect b = new Rect();
        for (int i = 0; i < snap.lists.size(); i++) {
            AccessibilityNodeInfo n = snap.lists.get(i);
            int w = snap.listWindow.get(i);
            if (w > bestWindow) continue;
            n.getBoundsInScreen(b);
            AccessibilityNodeInfo.CollectionInfo ci = n.getCollectionInfo();
            boolean horizontal = b.width() > b.height() * 2
                    || (ci != null && ci.getColumnCount() > 1 && ci.getRowCount() <= 1);
            if (horizontal) continue;
            int area = b.width() * b.height();
            if (w < bestWindow || area > bestArea) {
                best = n;
                bestArea = area;
                bestWindow = w;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------
    // Report
    // ------------------------------------------------------------------

    private void saveReport() {
        // A row tap keeps its own log, so it never replaces the last Check All report.
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(single ? "report.row" : "report", report.toString()).apply();
    }

    private void log(String line) {
        if (line.isEmpty()) {
            report.append('\n');
            return;
        }
        long t = System.currentTimeMillis() - runStart;
        report.append(String.format(Locale.US, "%5.1fs  ", t / 1000.0)).append(line).append('\n');
        android.util.Log.i("UpDroid", line);
    }

    private static String describe(Intent i) {
        if (i.getComponent() != null) return i.getComponent().flattenToShortString();
        String d = i.getAction() != null ? i.getAction() : "";
        if (i.getData() != null) d += " " + i.getData();
        return d;
    }
}
