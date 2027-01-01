package com.directgames.core

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings as Android
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * New versions of the app itself, as in DirectGames: read from the releases of its repository, with what is new in
 * them (the list under "Highlights" in a release's text), the file's size and its fingerprint.
 */
object Updates {
    enum class State { FOUND, LOADING, FAILED, READY }

    /** [news]: what each version brings that is not here yet, the newest first. */
    class New(val version: String, val url: String, val size: Long, val sum: String, val news: List<Pair<String, List<String>>>)

    var found by mutableStateOf<New?>(null); private set
    var state by mutableStateOf(State.FOUND); private set
    var done by mutableLongStateOf(0); private set
    /** What went wrong. */
    var says by mutableStateOf<String?>(null); private set
    /** Its page is on the screen. */
    var open by mutableStateOf(false); private set
    var looking by mutableStateOf(false); private set
    val part get() = found?.let { (done.toDouble() / it.size).toFloat().coerceIn(0f, 1f) } ?: 0f

    /** Whether version [a] is newer than [b]: 0.10 comes after 0.9. */
    internal fun newer(a: String, b: String): Boolean {
        val (x, y) = listOf(a, b).map { v -> v.split('.').map { it.toIntOrNull() ?: 0 } }
        for (i in 0 until maxOf(x.size, y.size)) (x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
        return false
    }

    /** The lines under "Highlights" of a release's text, without its signs for bold and links. */
    internal fun highlights(text: String): List<String> = text.lines().map { it.trim() }.dropWhile { !it.matches(Regex("#+\\s*Highlights", RegexOption.IGNORE_CASE)) }.drop(1).takeWhile { !it.startsWith("#") }
        .filter { it.startsWith("- ") || it.startsWith("* ") }.map { l -> l.drop(2).replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1").replace(Regex("\\*\\*|`"), "").trim() }.filter { it.isNotEmpty() }.take(6)

    /** What GitHub lists of the releases, against the version that is here. */
    internal fun read(json: String, have: String): New? {
        class R(val version: String, val text: String, val file: JSONObject)
        val a = JSONArray(json)
        val all = (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("draft") && !it.optBoolean("prerelease") }.mapNotNull { o ->
            val version = Regex("v?(\\d+(\\.\\d+)+)").matchEntire(o.optString("tag_name"))?.groupValues?.get(1) ?: return@mapNotNull null
            val files = o.optJSONArray("assets") ?: return@mapNotNull null
            val file = (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith("$version.apk") && it.optLong("size") > 0 && it.optString("digest").startsWith("sha256:") && it.optString("browser_download_url").startsWith("https://") } ?: return@mapNotNull null
            R(version, o.optString("body"), file)
        }.filter { newer(it.version, have) }.sortedWith { p, q -> if (newer(p.version, q.version)) -1 else if (newer(q.version, p.version)) 1 else 0 }
        val top = all.firstOrNull() ?: return null
        return New(top.version, top.file.getString("browser_download_url"), top.file.getLong("size"), top.file.getString("digest").removePrefix("sha256:").lowercase(), all.map { it.version to highlights(it.text) }.filter { it.second.isNotEmpty() })
    }

    private const val FROM = "https://api.github.com/repos/The412Banner/DirectGames-TV/releases?per_page=20"
    private const val EVERY = 6 * 3600_000L
    private val dir get() = File(Paths.files, "update").apply { mkdirs() }
    private val list get() = File(dir, "releases.json")
    /** Named by its fingerprint; it has this name only once that is right. */
    private fun ready(n: New) = File(dir, "${n.sum}.apk")
    private fun unfinished(n: New) = File(dir, "${n.sum}.part")
    fun have(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty()

    /** What was known when the app went away; and a look for something newer when the last one was long ago. */
    fun visit(a: Activity) {
        if (asked) { if (a.packageManager.canRequestPackageInstalls()) install(a) else asked = false }
        val app = a.applicationContext
        thread(name = "updates") {
            runCatching { take(read(list.readText(), have(app))) }
            if (System.currentTimeMillis() - list.lastModified() !in 0..EVERY) runCatching { look(app) }
        }
    }

    /** Opens the page; asked for in the settings, it looks anew. */
    fun show(c: Context, anew: Boolean) {
        open = true
        if (!anew || looking || state == State.LOADING) return
        val app = c.applicationContext
        looking = true; says = null
        thread(name = "updates") {
            val wrong = runCatching { look(app) }.exceptionOrNull()
            looking = false
            if (wrong != null) says = (wrong as? Problem)?.message ?: "Could not look for updates"
        }
    }
    fun hide() { open = false }

    private fun look(c: Context) {
        val r = Net.get(FROM, mapOf("User-Agent" to "DirectGames-TV", "Accept" to "application/vnd.github+json"))
        if (!r.good) throw Problem("Could not look for updates (${r.code})")
        val n = read(r.body, have(c))
        list.writeText(r.body)
        take(n)
    }

    @Synchronized private fun take(n: New?) {
        // What is loading goes on, also when something newer has come meanwhile.
        if (state == State.LOADING || n != null && n.sum == found?.sum) return
        // Files of other versions, and of the one that runs now.
        dir.listFiles().orEmpty().filter { it != list && (n == null || it != ready(n) && it != unfinished(n)) }.forEach { it.delete() }
        found = n; says = null
        done = if (n == null) 0 else if (ready(n).isFile) n.size else unfinished(n).length()
        state = if (n != null && ready(n).isFile) State.READY else State.FOUND
    }

    // ---- loading

    /** Loads it and, when its page is still open then, goes on to install it. */
    fun load(a: Activity) {
        val n = found ?: return
        if (state == State.LOADING) return
        state = State.LOADING; says = null
        thread(name = "update") {
            val wrong = runCatching { fetch(n) }.exceptionOrNull()
            if (wrong != null) { android.util.Log.w("DirectGames", "update", wrong); says = (wrong as? Problem)?.message ?: "Download stopped"; state = State.FAILED; return@thread }
            state = State.READY
            if (open) a.runOnUiThread { if (!a.isFinishing && a.hasWindowFocus()) install(a) }
        }
    }

    /** Only https, all the way; [from]: the bytes that are here already. */
    private fun connect(url: String, from: Long): HttpURLConnection {
        var at = URL(url)
        repeat(6) {
            if (at.protocol != "https") throw IOException("not https")
            val c = (at.openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = false; setRequestProperty("User-Agent", "DirectGames-TV"); if (from > 0) setRequestProperty("Range", "bytes=$from-") }
            when (val code = c.responseCode) {
                200, 206 -> return c
                301, 302, 303, 307, 308 -> at = URL(at, c.getHeaderField("Location") ?: throw IOException("no address"))
                else -> throw IOException("answer $code")
            }
        }
        throw IOException("sent around in circles")
    }

    private fun fetch(n: New) {
        val to = unfinished(n)
        // The file, and once more as much while Android installs it.
        if (dir.usableSpace < n.size * 2 - to.length()) throw Problem("Not enough space")
        var tries = 0
        while (to.length() < n.size) try {
            val had = to.length()
            val c = connect(n.url, had)
            try {
                RandomAccessFile(to, "rw").use { f ->
                    if (c.responseCode == 206) f.seek(had) else f.setLength(0)
                    val b = ByteArray(1 shl 16)
                    c.inputStream.use { i -> while (true) {
                        val r = i.read(b); if (r < 0) break
                        f.write(b, 0, r); done = f.filePointer
                        if (done > n.size) break
                    } }
                }
            } finally { c.disconnect() }
            if (to.length() > had) tries = 0 else throw IOException("nothing came")
        } catch (e: IOException) { if (++tries > 4) throw e; Thread.sleep(1000L * tries) }
        if (to.length() != n.size || sum(to) != n.sum) { to.delete(); done = 0; throw Problem("The update is damaged") }
        if (!to.renameTo(ready(n))) throw Problem("Not enough space")
    }

    internal fun sum(f: File): String {
        val m = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val r = i.read(b); if (r < 0) break; m.update(b, 0, r) } }
        return m.digest().joinToString("") { "%02x".format(java.util.Locale.US, it) }
    }

    // ---- installing

    private var asked = false
    private const val ANSWER = ".UPDATE"

    /** Hands the file to Android, which asks the user. The first time it sends the user to the switch that allows it. */
    fun install(a: Activity) {
        val n = found ?: return
        if (!a.packageManager.canRequestPackageInstalls()) {
            asked = true
            // Boxes keep that switch in different places.
            for (i in listOf(Intent(Android.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")), Intent(Android.ACTION_MANAGE_UNKNOWN_APP_SOURCES), Intent(Android.ACTION_SECURITY_SETTINGS), Intent(Android.ACTION_SETTINGS)))
                if (runCatching { a.startActivity(i) }.isSuccess) return
            asked = false; says = "Allow DirectGames-TV to install apps in the box's settings"
            return
        }
        asked = false; says = null
        thread(name = "install") {
            runCatching {
                val f = ready(n)
                if (!f.isFile || sum(f) != n.sum) { f.delete(); done = 0; state = State.FOUND; throw Problem("The update is damaged") }
                hear(a.applicationContext)
                val i = a.packageManager.packageInstaller
                i.mySessions.forEach { runCatching { i.abandonSession(it.sessionId) } }
                val id = i.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(a.packageName); setSize(f.length()) })
                i.openSession(id).use { s ->
                    s.openWrite("DirectGames-TV", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o, 1 shl 16) }; s.fsync(o) }
                    val back = Intent(a.packageName + ANSWER).setPackage(a.packageName)
                    s.commit(PendingIntent.getBroadcast(a, 5, back, PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender)
                }
            }.onFailure { android.util.Log.w("DirectGames", "install", it); says = (it as? Problem)?.message ?: "The update could not be installed" }
        }
    }

    private var ear: BroadcastReceiver? = null

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun hear(app: Context) {
        if (ear != null) return
        ear = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    @Suppress("DEPRECATION") PackageInstaller.STATUS_PENDING_USER_ACTION -> i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
                    // The user has thought better of it.
                    PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> {}
                    else -> { android.util.Log.w("DirectGames", "install: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)); says = "The update could not be installed" }
                }
            }
        }.also { if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(it, IntentFilter(app.packageName + ANSWER), Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(it, IntentFilter(app.packageName + ANSWER)) }
    }
}
