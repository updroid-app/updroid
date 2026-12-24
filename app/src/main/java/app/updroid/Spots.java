package app.updroid;

import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The five update places, how to open each one, and which buttons the
 * auto-tap service presses once it's there.
 *
 * Labels are listed in English and Spanish. Google renames menus now and
 * then; when that happens, the label lists here are what needs updating.
 */
final class Spots {

    static final String PLAY_STORE = "com.android.vending";
    static final String PLAY_SERVICES = "com.google.android.gms";

    /** One way to open a screen. exact=false means it's a nearby fallback page. */
    static final class Route {
        final Intent intent;
        final boolean exact;
        /** Opens the final screen itself: skip straight to the last tap. */
        final boolean end;
        /** One of Google's own pages: used only on phones made by Google. */
        final boolean googleOnly;

        Route(Intent intent, boolean exact, boolean end, boolean googleOnly) {
            this.intent = intent;
            this.exact = exact;
            this.end = end;
            this.googleOnly = googleOnly;
        }

        /** This route may be used on this phone. */
        boolean usable() {
            return Maker.usesRoute(Phone.maker(), googleOnly);
        }
    }

    /** One button for the auto-tap service to press. */
    static final class Tap {
        final List<String> labels;
        boolean optional;
        boolean partial;
        int waitTries;          // 0 = the usual wait
        Tap via;

        Tap(String... labels) {
            this.labels = Arrays.asList(labels);
        }

        /** Wait longer for this button (e.g. while a check runs). */
        Tap waitTries(int n) {
            waitTries = n;
            return this;
        }

        Tap optional() {
            optional = true;
            return this;
        }

        /** Match labels that merely contain the text (e.g. "Signed in as …"). */
        Tap partial() {
            partial = true;
            return this;
        }

        /** If not found, press this other button first, then look again. */
        Tap via(Tap other) {
            via = other;
            return this;
        }
    }

    static final class Spot {
        final String id;
        final String title;
        final int icon;
        final int titleRes;    // shown on screen; [title] stays English for the run report
        final int hintRes;     // the path to do it by hand
        final List<Route> routes = new ArrayList<>();
        final List<Tap> taps = new ArrayList<>();
        /** Texts that mean a check or update is already under way: done, press nothing. */
        final List<String> busy = new ArrayList<>();
        /**
         * Texts that mean "up to date". These also show next to the check
         * button, so they only count when the button is missing.
         */
        final List<String> idle = new ArrayList<>();
        /** Buttons that mean an update is waiting for the user (UpDroid never presses them). */
        final List<String> pending = new ArrayList<>();

        Spot(String id, String title, int titleRes, int icon, int hintRes) {
            this.id = id;
            this.title = title;
            this.icon = icon;
            this.titleRes = titleRes;
            this.hintRes = hintRes;
        }

        Spot route(Intent intent, boolean exact) {
            routes.add(new Route(intent, exact, false, false));
            return this;
        }

        /** A route to Google's own page, which on other makers' phones isn't the phone's real one. */
        Spot routeGoogleOnly(Intent intent) {
            routes.add(new Route(intent, true, false, true));
            return this;
        }

        /** A route that lands right on the check screen. */
        Spot routeToEnd(Intent intent) {
            routes.add(new Route(intent, true, true, false));
            return this;
        }

        Spot tap(Tap t) {
            taps.add(t);
            return this;
        }

        Spot busy(String... texts) {
            busy.addAll(Arrays.asList(texts));
            return this;
        }

        /** Buttons that install an update; UpDroid presses them (never restart buttons). */
        final List<String> install = new ArrayList<>();

        Spot install(String... texts) {
            install.addAll(Arrays.asList(texts));
            return this;
        }

        /** Its updates can be large (system images): don't start them on mobile data. */
        boolean wifiOnly;

        Spot wifiOnly() {
            wifiOnly = true;
            return this;
        }

        /** On phones not made by Google, this spot's page is the maker's own, with its own words. */
        boolean makerPage;

        Spot makerPage() {
            makerPage = true;
            return this;
        }

        /** The path to do it by hand: Pixel's, or a neutral one for system updates on other phones. */
        int hint() {
            return Maker.showsPixelHint(Phone.maker(), wifiOnly)
                    ? hintRes : R.string.hint_other_maker;
        }

        /** Texts that mean an update is waiting even when there's no button to press. */
        final List<String> pendingText = new ArrayList<>();

        Spot pendingText(String... texts) {
            pendingText.addAll(Arrays.asList(texts));
            return this;
        }

        Spot pending(String... texts) {
            pending.addAll(Arrays.asList(texts));
            return this;
        }

        /** "Up to date" counts once the page has settled, without waiting out the button search. */
        boolean idleEarly;

        Spot idleEarly() {
            idleEarly = true;
            return this;
        }

        Spot idle(String... texts) {
            idle.addAll(Arrays.asList(texts));
            return this;
        }
    }

    private static final String[] CHECK = {
            "Check for update", "Check for updates",
            "Buscar actualizaciones", "Buscar actualización",
            "Comprobar si hay actualizaciones", "Verificar actualizaciones"};

    /** System Update and Google Play System Update, already checking or with an update waiting. */
    private static final String[] SYSTEM_BUSY = {
            "Checking for update", "Checking for updates", "Installing", "Downloading",
            "Buscando actualizaciones", "Buscando actualización", "Instalando", "Descargando"};

    /** Buttons that need the user: a restart. UpDroid never presses these. */
    private static final String[] SYSTEM_PENDING = {
            "Restart now", "Restart to update", "Reiniciar ahora", "Reiniciar para actualizar"};

    /** Buttons that download or install a system update. UpDroid presses these. */
    private static final String[] SYSTEM_INSTALL = {
            "Download and install", "Install now", "Resume", "Install",
            "Descargar e instalar", "Instalar ahora", "Reanudar", "Instalar"};

    private static final String[] SYSTEM_IDLE = {
            "Your system is up to date", "Your system is up-to-date", "Your device is up to date",
            "Tu dispositivo está actualizado", "El dispositivo está actualizado",
            "El sistema está actualizado", "Tu sistema está actualizado"};

    static List<Spot> all() {
        List<Spot> s = new ArrayList<>();

        s.add(new Spot("system", "System Update", R.string.spot_system, R.drawable.ic_system,
                R.string.hint_system)
                .route(new Intent("android.settings.SYSTEM_UPDATE_SETTINGS"), true)
                // Google's own page in Play services: on other makers' phones it isn't the phone's.
                .routeGoogleOnly(component(PLAY_SERVICES, "com.google.android.gms.update.SystemUpdateActivity"))
                .route(new Intent(Settings.ACTION_SETTINGS), false)
                .tap(new Tap(CHECK))
                .busy(SYSTEM_BUSY)
                .pending(SYSTEM_PENDING)
                .install(SYSTEM_INSTALL)
                .wifiOnly()
                .makerPage()
                .idle(SYSTEM_IDLE));

        s.add(new Spot("mainline", "Google Play System Update", R.string.spot_mainline, R.drawable.ic_shield,
                R.string.hint_mainline)
                .route(new Intent("android.settings.MODULE_UPDATE_SETTINGS"), true)
                .route(component(PLAY_STORE, "com.google.android.finsky.systemupdateactivity.SettingsSecurityEntryPoint"), true)
                .route(component(PLAY_STORE, "com.google.android.finsky.systemupdateactivity.SystemUpdateActivity"), true)
                .route(new Intent(Settings.ACTION_SETTINGS), false)
                .tap(new Tap(CHECK))
                .busy(SYSTEM_BUSY)
                .pending(SYSTEM_PENDING)
                .install(SYSTEM_INSTALL)
                .wifiOnly()
                .idle(SYSTEM_IDLE));

        s.add(new Spot("services", "Google System Services", R.string.spot_services, R.drawable.ic_services,
                R.string.hint_services)
                // Seen on a Pixel on Android 17, Dec 2026: the System services page is a Play Store screen.
                .routeToEnd(component(PLAY_STORE, "com.google.android.finsky.systemservicesactivity.SystemServicesActivity"))
                .route(component(PLAY_SERVICES, "com.google.android.gms.app.settings.GoogleSettingsLink"), true)
                .route(component(PLAY_SERVICES, "com.google.android.gms.app.settings.GoogleSettingsActivity"), true)
                .route(new Intent(Settings.ACTION_SETTINGS), false)
                .tap(new Tap("All services", "Todos los servicios").optional())
                .tap(new Tap("System services", "Servicios del sistema")
                        .via(new Tap("Privacy & security", "Privacidad y seguridad")))
                .tap(new Tap(CHECK))
                // That page has no check button: it shows "Up to date" or an Update button per service.
                // On a component's own Play page, after pressing Update: "Pending", "Installing", "Cancel".
                .busy("Updating", "Pending", "Installing", "Downloading", "Actualizando", "Pendiente",
                        "Instalando", "Descargando")
                .install("Update all", "Actualizar todo", "Update", "Actualizar")
                // Play lists hidden components under "Available updates" with no button:
                // it installs them in the background, so the row must not say up to date.
                .pendingText("Available updates", "Actualizaciones disponibles")
                .idleEarly()
                .idle("Up to date", "Actualizado", "Actualizados"));

        s.add(new Spot("playstore", "Play Store", R.string.spot_playstore, R.drawable.ic_store,
                R.string.hint_playstore)
                .route(launcher(PLAY_STORE), true)
                .tap(new Tap("Signed in as", "Account and settings", "Sesión iniciada como",
                        "Cuenta y configuración").partial().optional())
                // In the account menu, Settings sits below the fold: required, so UpDroid scrolls to it.
                .tap(new Tap("Settings", "Configuración", "Ajustes"))
                .tap(new Tap("About", "Información", "Acerca de"))
                .tap(new Tap("Update Play Store", "Actualizar Play Store"))
                .idle("Play Store is up to date", "Google Play Store is up to date",
                        "Google Play Store está actualizada", "Google Play Store está actualizado", "Play Store está actualizada",
                        "Play Store está actualizado", "A new version of Google Play Store will be"));

        s.add(new Spot("apps", "App Updates", R.string.spot_apps, R.drawable.ic_apps,
                R.string.hint_apps)
                // Play's own "my downloads" link opens Manage apps & device, whose
                // "All apps up to date" line leads to Downloads. The profile-menu path
                // is the fallback. Steps that aren't on screen are skipped.
                .route(new Intent("com.google.android.finsky.VIEW_MY_DOWNLOADS").setPackage(PLAY_STORE), true)
                .route(launcher(PLAY_STORE), true)
                .tap(new Tap("Signed in as", "Account and settings", "Sesión iniciada como",
                        "Cuenta y configuración").partial().optional())
                // Newer Play builds have no Downloads item in the menu. There, Downloads is
                // reached from Manage apps & device by tapping its "All apps up to date"
                // (or "Updates available") line.
                .tap(new Tap("Downloads", "Descargas", "Manage apps & device",
                        "Administrar apps y dispositivo", "Gestionar apps y dispositivo").optional())
                .tap(new Tap("All apps up to date", "Updates available", "Update available",
                        "Todas las apps están actualizadas", "Actualizaciones disponibles",
                        "Actualización disponible").partial().optional())
                .tap(new Tap("Check for updates", "Buscar actualizaciones", "Update all",
                        "Actualizar todo", "Actualizar todas"))
                // If the check finds updates, install them all (about 10 seconds to show up).
                .tap(new Tap("Update all", "Actualizar todo", "Actualizar todas").optional().waitTries(28))
                // Downloads says "Cancel all" while updating; Manage apps' overview says "Updating apps…".
                .busy("Cancel all", "Cancelar todo", "Updating apps", "Actualizando apps",
                        "Actualizando aplicaciones")
                // Only counts after the check: idle texts are read when a check ends.
                .idle("All your apps are up to date", "You're all set", "All apps up to date",
                        "Todas las apps están actualizadas",
                        "Todas tus apps están actualizadas"));

        return s;
    }

    /** The spots Check All goes through: all of them, or fewer in the Play version (see Edition). */
    static List<Spot> checked() {
        List<Spot> s = all();
        s.removeIf(spot -> !Edition.checks(BuildConfig.PLAY, spot.id));
        return s;
    }

    // ------------------------------------------------------------------
    // Direct links, learned on the phone
    //
    // Google doesn't publish links to these screens, and their internal
    // names change between versions. So the first time auto-tap reaches a
    // check button, it remembers which screen that was, and opens it
    // directly from then on. A screen that turns out not to work (the
    // button isn't there, or it can't be opened) is never used again.
    // ------------------------------------------------------------------

    static Intent direct(android.content.Context c, Spot spot) {
        String v = prefs(c).getString(spot.id + ".direct", null);
        if (v == null || v.indexOf('/') < 0) return null;
        ComponentName cn = ComponentName.unflattenFromString(v);
        return cn == null ? null : new Intent().setComponent(cn);
    }

    static void learnDirect(android.content.Context c, Spot spot, String screen) {
        android.content.SharedPreferences p = prefs(c);
        if (p.getStringSet(spot.id + ".bad", new java.util.HashSet<>()).contains(screen)) return;
        // Only remember screens another app lets us open, and never an app's
        // home screen (that's no shortcut at all).
        try {
            ComponentName cn = ComponentName.unflattenFromString(screen);
            android.content.pm.ActivityInfo ai = c.getPackageManager().getActivityInfo(cn, 0);
            if (!ai.exported) return;
            Intent home = c.getPackageManager().getLaunchIntentForPackage(cn.getPackageName());
            if (home != null) {
                android.content.pm.ResolveInfo ri = c.getPackageManager().resolveActivity(home, 0);
                String homeCls = ri != null && ri.activityInfo != null
                        ? (ri.activityInfo.targetActivity != null ? ri.activityInfo.targetActivity : ri.activityInfo.name)
                        : home.getComponent() != null ? home.getComponent().getClassName() : null;
                String cls = ai.targetActivity != null ? ai.targetActivity : ai.name;
                if (cls.equals(homeCls) || cn.getClassName().equals(homeCls)) return;
            }
        } catch (Exception e) {
            return;
        }
        p.edit().putString(spot.id + ".direct", screen).apply();
    }

    static void forgetDirect(android.content.Context c, Spot spot) {
        android.content.SharedPreferences p = prefs(c);
        String v = p.getString(spot.id + ".direct", null);
        java.util.Set<String> bad = new java.util.HashSet<>(
                p.getStringSet(spot.id + ".bad", new java.util.HashSet<>()));
        if (v != null) bad.add(v);
        p.edit().remove(spot.id + ".direct").putStringSet(spot.id + ".bad", bad).apply();
    }

    private static android.content.SharedPreferences prefs(android.content.Context c) {
        return c.getSharedPreferences(AutoTapService.PREFS, android.content.Context.MODE_PRIVATE);
    }

    private static Intent component(String pkg, String cls) {
        return new Intent().setComponent(new ComponentName(pkg, cls));
    }

    private static Intent launcher(String pkg) {
        return new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(pkg);
    }

    private Spots() {
    }
}
