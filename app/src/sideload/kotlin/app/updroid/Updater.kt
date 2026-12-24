package app.updroid

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * Finds, downloads, and installs UpDroid's own new versions. This is the only code in
 * UpDroid that goes online, and only [MainActivity] uses it: the accessibility service
 * never does. The Play version has an empty one in its place.
 *
 * Both addresses are fixed. From GitHub's answer it takes only the version number and
 * the notes, as plain text. Before installing, the download must be UpDroid, newer than
 * this one, and signed with the same key; then Android asks the user to confirm.
 *
 * It lives as long as the app does, so a rotation doesn't stop a download. Everything
 * except the work on [worker] runs on the main thread.
 */
internal object Updater {

    private const val RELEASE = "https://api.github.com/repos/updroid-app/updroid/releases/latest"
    private const val APK = "https://github.com/updroid-app/updroid/releases/download/latest/UpDroid.apk"
    private const val STATUS = "app.updroid.UPDATE_STATUS"
    private const val EXTRA_JOB = "app.updroid.JOB"

    private const val VERSION = "update.version"
    private const val NOTES = "update.notes"
    private const val CHECKED = "update.checked"

    private const val TAG = "UpDroid"
    private const val TIMEOUT = 15_000
    private const val RETRY_AFTER = 10 * 60 * 1000L
    private const val MAX_ANSWER = 256 * 1024
    private const val MAX_APK = 50L * 1024 * 1024
    private const val MAX_REDIRECTS = 5

    /** Debug builds only: CI puts a newer test build here, to install instead of a download. */
    private const val TEST_APK = "test-update.apk"

    /** The newer version, once one has been found. */
    var found by mutableStateOf<NewVersion?>(null)
        private set

    var step by mutableStateOf(UpdateStep.READY)
        private set

    /** How much has been downloaded, 0 to 1, or null when GitHub didn't say how big the file is. */
    var progress by mutableStateOf<Float?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    /** The download or install going on. A new one, or [stop], makes older ones give up. */
    @Volatile
    private var job = 0

    private var checking = false
    private var lastTry = 0L
    private var inFront = false
    private var listening = false

    /** Android's install prompt, when it came while UpDroid wasn't in front or Check All was running. */
    private var prompt: Intent? = null

    // ------------------------------------------------------------------
    // Called by MainActivity
    // ------------------------------------------------------------------

    fun onResume(c: Context) {
        inFront = true
        val app = c.applicationContext
        if (found == null) load(app)
        // Never during Check All: the service presses Update buttons, and only the user may
        // press the one on this prompt. This runs again when the run ends.
        if (AutoTapService.isRunning()) return
        // Back from Settings with the switch on: go on with the update.
        if (step == UpdateStep.ALLOW && app.packageManager.canRequestPackageInstalls()) update(app)
        prompt?.let { show(app, it) }
        check(app)
    }

    fun onPause() {
        inFront = false
    }

    /** Update was tapped. */
    fun update(c: Context) {
        if (step == UpdateStep.DOWNLOADING) return
        val app = c.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            step = UpdateStep.ALLOW
            return
        }
        listen(app)
        val mine = ++job
        prompt = null
        progress = 0f
        step = UpdateStep.DOWNLOADING
        worker.execute {
            val file = File(app.cacheDir, "update.apk")
            var ready = false
            try {
                if (!copyTestApk(app, file)) download(file, mine)
                checkApk(app, file)
                ready = true
                install(app, file, mine)
            } catch (e: Exception) {
                val failed = if (ready) UpdateStep.INSTALL_FAILED else UpdateStep.DOWNLOAD_FAILED
                if (mine == job) Log.w(TAG, "update failed: $e")
                main.post { if (mine == job) step = failed }
            } finally {
                file.delete()
            }
        }
    }

    /** Opens Android's switch that lets UpDroid install apps. */
    fun openSettings(c: Context) {
        c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")))
    }

    /** Stops a download or an install that isn't confirmed yet, and goes back to the notes. */
    fun stop(c: Context) {
        val app = c.applicationContext
        job++
        prompt = null
        step = UpdateStep.READY
        worker.execute { dropSessions(app) }
    }

    /** Debug builds only, for CI: shows [version] as found, or forgets it when it's empty. */
    fun pretend(c: Context, version: String?) {
        if (!debuggable(c)) return
        val edit = prefs(c).edit()
        if (version.isNullOrEmpty()) {
            edit.remove(VERSION).remove(NOTES).remove(CHECKED).apply()
            found = null
        } else {
            edit.putString(VERSION, version).putString(NOTES, "- First test note.\n- Second test note.")
                .putLong(CHECKED, System.currentTimeMillis()).apply()
            load(c)
        }
    }

    // ------------------------------------------------------------------
    // Finding a new version
    // ------------------------------------------------------------------

    /** The version found by an earlier check, until UpDroid has been updated to it. */
    private fun load(c: Context) {
        val prefs = prefs(c)
        val version = prefs.getString(VERSION, null) ?: return
        if (Releases.isNewer(version, BuildConfig.VERSION_NAME)) {
            found = NewVersion(version, Releases.notes(prefs.getString(NOTES, null).orEmpty()))
        } else {
            found = null
            prefs.edit().remove(VERSION).remove(NOTES).apply()
        }
    }

    /** Asks GitHub, at most once a day. When that fails, nothing shows and a later opening tries again. */
    private fun check(app: Context) {
        if (checking || !Releases.isDue(prefs(app).getLong(CHECKED, 0), System.currentTimeMillis())) return
        // UpDroid's screen also comes back between the pages of a run.
        val now = SystemClock.elapsedRealtime()
        if (lastTry != 0L && now - lastTry < RETRY_AFTER) return
        lastTry = now
        checking = true
        worker.execute {
            val answer = try {
                val json = JSONObject(ask())
                json.getString("tag_name") to json.optString("body")
            } catch (e: Exception) {
                Log.d(TAG, "no answer about new versions: $e")
                null
            }
            main.post {
                checking = false
                if (answer != null) save(app, answer.first, answer.second)
            }
        }
    }

    private fun save(app: Context, tag: String, notes: String) {
        prefs(app).edit().putLong(CHECKED, System.currentTimeMillis()).apply()
        val version = Releases.version(tag) ?: return
        prefs(app).edit().putString(VERSION, version).putString(NOTES, notes).apply()
        // Not while the panel is busy with the version it shows.
        if (step == UpdateStep.READY) load(app)
    }

    /** GitHub's answer about the newest release. */
    private fun ask(): String {
        val connection = open(URL(RELEASE))
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub answered ${connection.responseCode}")
            }
            val out = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                copy(input, MAX_ANSWER.toLong()) { bytes, count -> out.write(bytes, 0, count) }
            }
            return out.toString("UTF-8")
        } finally {
            connection.disconnect()
        }
    }

    // ------------------------------------------------------------------
    // Downloading and installing it
    // ------------------------------------------------------------------

    /**
     * Android would otherwise add the phone's model and Android version to every request.
     * GitHub still sees the phone's IP address, as with any connection.
     */
    private fun open(url: URL): HttpURLConnection = (url.openConnection() as HttpURLConnection).apply {
        setRequestProperty("User-Agent", "UpDroid")
        connectTimeout = TIMEOUT
        readTimeout = TIMEOUT
        useCaches = false
        instanceFollowRedirects = false
    }

    private fun download(file: File, mine: Int) {
        var url = URL(APK)
        repeat(MAX_REDIRECTS) {
            if (!Releases.mayDownloadFrom(url.protocol, url.host)) throw IOException("sent to ${url.host}")
            val connection = open(url)
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    // GitHub sends every download on to the place where it keeps the files.
                    url = URL(url, connection.getHeaderField("Location") ?: throw IOException("sent nowhere"))
                    return@repeat
                }
                if (code != HttpURLConnection.HTTP_OK) throw IOException("GitHub answered $code")
                save(connection, file, mine)
                return
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("sent on too many times")
    }

    private fun save(connection: HttpURLConnection, file: File, mine: Int) {
        val size = connection.contentLengthLong
        var done = 0L
        var shown = 0
        main.post { if (mine == job) progress = if (size > 0) 0f else null }
        file.outputStream().use { out ->
            connection.inputStream.use { input ->
                copy(input, MAX_APK) { bytes, count ->
                    if (mine != job) throw IOException("stopped")
                    out.write(bytes, 0, count)
                    done += count
                    val percent = if (size > 0) (done * 100 / size).toInt() else 0
                    if (percent != shown) {
                        shown = percent
                        main.post { if (mine == job) progress = percent / 100f }
                    }
                }
            }
        }
        Log.d(TAG, "downloaded $done bytes")
    }

    /** Reads to the end, and gives up on more than [limit] bytes. */
    private inline fun copy(input: InputStream, limit: Long, write: (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return
            total += count
            if (total > limit) throw IOException("too big")
            write(buffer, count)
        }
    }

    /** The file must be UpDroid, newer than this one, and signed with the same key. Android checks the key again. */
    private fun checkApk(app: Context, file: File) {
        val pm = app.packageManager
        val certificates = PackageManager.GET_SIGNING_CERTIFICATES
        // Early Android 13 reads a file's certificates only when the old flag is there too.
        @Suppress("DEPRECATION")
        val both = certificates or PackageManager.GET_SIGNATURES
        val new = pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(both.toLong()))
            ?: throw IOException("refused: not an app")
        val own = pm.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(certificates.toLong()))
        if (new.packageName != app.packageName) throw IOException("refused: another app")
        if (new.longVersionCode <= own.longVersionCode) throw IOException("refused: not newer")
        val newKeys = new.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        val ownKeys = own.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        if (newKeys.isEmpty() || newKeys != ownKeys) throw IOException("refused: another key")
    }

    /** Forgets updates that were never confirmed: Android's prompt for one can't install it anymore. */
    private fun dropSessions(app: Context) {
        val installer = app.packageManager.packageInstaller
        installer.mySessions.forEach { old ->
            try {
                installer.abandonSession(old.sessionId)
            } catch (e: SecurityException) {
                Log.d(TAG, "an old install is already gone")
            }
        }
    }

    /** Hands the file to Android, which then asks the user: see [receiver]. */
    private fun install(app: Context, file: File, mine: Int) {
        val installer = app.packageManager.packageInstaller
        dropSessions(app)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(file.length())
            // UpDroid may update itself without asking. It always asks.
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("UpDroid.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                if (mine != job) throw IOException("stopped")
                val status = Intent(STATUS).setPackage(app.packageName).putExtra(EXTRA_JOB, mine)
                // Mutable, because Android adds the result to it.
                session.commit(PendingIntent.getBroadcast(app, id, status,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender)
            }
        } catch (e: Exception) {
            installer.abandonSession(id)
            throw e
        }
    }

    private fun listen(app: Context) {
        if (listening) return
        listening = true
        app.registerReceiver(receiver, IntentFilter(STATUS), Context.RECEIVER_NOT_EXPORTED)
    }

    /** What Android says about the install. Not exported, so no other app can send this. */
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.getIntExtra(EXTRA_JOB, -1) != job) return
            when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    step = UpdateStep.READY
                    val ask = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: return
                    if (inFront && !AutoTapService.isRunning()) show(c.applicationContext, ask) else prompt = ask
                }
                // On success Android closes UpDroid. Cancel leaves the notes showing.
                PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> step = UpdateStep.READY
                else -> {
                    Log.w(TAG, "update failed: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                    step = UpdateStep.INSTALL_FAILED
                }
            }
        }
    }

    private fun show(app: Context, ask: Intent) {
        prompt = null
        app.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ------------------------------------------------------------------

    private fun copyTestApk(app: Context, file: File): Boolean {
        val test = File(app.filesDir, TEST_APK)
        if (!debuggable(app) || !test.exists()) return false
        test.copyTo(file, overwrite = true)
        return true
    }

    private fun debuggable(c: Context): Boolean =
        c.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences(AutoTapService.PREFS, Context.MODE_PRIVATE)
}
