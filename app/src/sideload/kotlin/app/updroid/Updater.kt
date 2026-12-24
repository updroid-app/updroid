package app.updroid

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * Finds UpDroid's own new versions. This is the only code in UpDroid that goes online,
 * and only [MainActivity] uses it: the accessibility service never does. The Play
 * version has an empty one in its place.
 *
 * It downloads and installs nothing: Update opens the website, which has the download.
 * Google Play Protect blocked 1.3, which could go online and install apps too.
 *
 * Both addresses are fixed. From GitHub's answer it takes only the version number and
 * the notes, as plain text. Everything except the work on [worker] runs on the main thread.
 */
internal object Updater {

    private const val RELEASE = "https://api.github.com/repos/updroid-app/updroid/releases/latest"
    private const val SITE = "https://updroid.app/"

    private const val VERSION = "update.version"
    private const val NOTES = "update.notes"
    private const val CHECKED = "update.checked"

    private const val TAG = "UpDroid"
    private const val TIMEOUT = 15_000
    private const val RETRY_AFTER = 10 * 60 * 1000L
    private const val MAX_ANSWER = 256 * 1024

    /** The newer version, once one has been found. */
    var found by mutableStateOf<NewVersion?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var checking = false
    private var lastTry = 0L

    // ------------------------------------------------------------------
    // Called by MainActivity
    // ------------------------------------------------------------------

    fun onResume(c: Context) {
        val app = c.applicationContext
        if (found == null) load(app)
        // Not during Check All, when this screen comes back between the pages.
        if (AutoTapService.isRunning()) return
        check(app)
    }

    /** Update was tapped: opens the website, where the newest version is. */
    fun openSite(c: Context) = c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SITE)))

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
        load(app)
    }

    /** GitHub's answer about the newest release. */
    private fun ask(): String {
        val connection = open(URL(RELEASE))
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub answered ${connection.responseCode}")
            }
            return connection.inputStream.use(::read)
        } finally {
            connection.disconnect()
        }
    }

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

    /** Reads to the end, and gives up on more than [MAX_ANSWER] bytes. */
    private fun read(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return out.toString("UTF-8")
            if (out.size() + count > MAX_ANSWER) throw IOException("too big")
            out.write(buffer, 0, count)
        }
    }

    // ------------------------------------------------------------------

    private fun debuggable(c: Context): Boolean =
        c.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences(AutoTapService.PREFS, Context.MODE_PRIVATE)
}
