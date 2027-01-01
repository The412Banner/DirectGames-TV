package com.directgames.xbox

import com.directgames.core.Net
import com.directgames.core.Problem
import com.directgames.core.Reply
import com.directgames.core.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale
import java.util.TimeZone

/**
 * Xbox Cloud Gaming: finds a game, gets a console for it and passes the two sides' offers along; the picture
 * itself comes through play/Stream.kt. From DirectGames (native/stores/src/shop/xbox/stream.rs, GPL-3.0). The
 * requests are as Greenlight by unknownskl (MIT) and Better xCloud by redphx (MIT) make them.
 */
object Cloud {
    private const val AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/119.0.0.0 Safari/537.36 Edg/119.0.0.0"
    private const val NOT_HERE = "This game cannot be streamed with this account"
    private const val ODD = "Xbox gave an answer we do not understand"

    class Region(val name: String, val address: String, val usual: Boolean)
    /** The right to stream, good for some hours; only kept in memory. [pass]: with Game Pass, not only free and own games. */
    private class Ticket(val token: String, val regions: List<Region>, val pass: Boolean, val until: Long)
    /** A console that is ours. [os]: what we say we are; it decides how large the picture is. */
    private class Console(val base: String, val token: String, val path: String, val os: String)

    private var ticket: Ticket? = null
    @Volatile private var console: Console? = null

    private fun device(os: String) = JSONObject()
        .put("appInfo", JSONObject().put("env", JSONObject().put("clientAppId", "www.xbox.com").put("clientAppType", "browser").put("clientAppVersion", "21.1.98").put("clientSdkVersion", "8.5.3").put("httpEnvironment", "prod").put("sdkInstallId", "")))
        .put("dev", JSONObject().put("hw", JSONObject().put("make", "Microsoft").put("model", "unknown").put("sdktype", "web")).put("os", JSONObject().put("name", os).put("ver", "22631.2715").put("platform", "desktop"))
            .put("displayInfo", JSONObject().put("dimensions", JSONObject().put("widthInPixels", 1920).put("heightInPixels", 1080)).put("pixelDensity", JSONObject().put("dpiX", 2).put("dpiY", 2))).put("browser", JSONObject().put("browserName", "chrome").put("browserVersion", "119.0"))).toString()

    private fun ask(base: String, token: String, os: String, method: String, path: String, body: JSONObject? = null): Reply =
        Net.send(method, base + path, mapOf("Authorization" to "Bearer $token", "Accept" to "application/json", "Content-Type" to "application/json", "X-Gssv-Client" to "XboxComBrowser", "X-MS-Device-Info" to device(os), "User-Agent" to AGENT), body?.toString())

    private fun Reply.orProblem(): Reply = if (good) this else throw Problem(when (code) { 401, 403 -> NOT_HERE; 429, in 500..599 -> "Xbox does not answer right now"; else -> "Xbox refused ($code)" })

    @Synchronized private fun ticket(): Ticket {
        ticket?.takeIf { it.until > System.currentTimeMillis() }?.let { return it }
        val right = Account.right("http://gssv.xboxlive.com/").token
        var refused = 0
        for ((offer, pass) in listOf("xgpuweb" to true, "xgpuwebf2p" to false)) {
            val r = Net.send("POST", "https://$offer.gssv-play-prod.xboxlive.com/v2/login/user", mapOf("Content-Type" to "application/json", "Cache-Control" to "no-store", "x-gssv-client" to "XboxComBrowser"), JSONObject().put("token", right).put("offeringId", offer).toString())
            if (!r.good) { refused = r.code; continue }
            val all = r.json.optJSONObject("offeringSettings")?.optJSONArray("regions").objects().map { Region(it.optString("name"), it.optString("baseUri").trimEnd('/'), it.optBoolean("isDefault")) }.filter { it.address.startsWith("https://") }
            if (all.isEmpty()) continue
            return Ticket(r.json.getString("gsToken"), all, pass, System.currentTimeMillis() + (r.json.optLong("durationInSeconds").coerceIn(600, 86_400) - 300) * 1000).also { ticket = it }
        }
        throw Problem(if (refused >= 500 || refused == 429) "Xbox does not answer right now" else "Cloud gaming is not offered to this account or in this country")
    }
    private fun base(t: Ticket) = (t.regions.firstOrNull { it.name == Settings.region } ?: t.regions.firstOrNull { it.usual } ?: t.regions[0]).address

    fun regions(): List<Region> = ticket().regions
    fun hasPass() = ticket().pass
    fun forget() { stop(); ticket = null }

    private fun get(path: String): Reply { val t = ticket(); return ask(base(t), t.token, "windows", "GET", path) }

    /** One game as Microsoft streams it: its name there, the store's number, and whether it is the user's own. */
    class Title(val id: String, val product: String, val own: Boolean)
    private fun titles(path: String): List<Title> = get(path).orProblem().json.optJSONArray("results").objects().mapNotNull { t ->
        val d = t.optJSONObject("details") ?: return@mapNotNull null
        val id = t.optString("titleId"); val product = d.optString("productId").uppercase()
        if (id.isEmpty() || id.length > 64 || !Catalog.isId(product)) null else Title(id, product, d.optBoolean("hasEntitlement") || d.optBoolean("isFreeInStore"))
    }
    fun titles() = titles("/v2/titles")
    /** What was played last, on any device. */
    fun recent(): List<Title> = runCatching { titles("/v2/titles/mru?mr=25") }.getOrDefault(emptyList())

    /** Gets a console with the game on it; that can take a minute, or longer when many wait. [going]: false ends it. */
    fun start(title: String, say: (String) -> Unit, going: () -> Boolean) {
        stop()
        val t = ticket(); val base = base(t)
        say("Looking for a free console…")
        fun play(os: String) = ask(base, t.token, os, "POST", "/v5/sessions/cloud/play", JSONObject().put("clientSessionId", "").put("titleId", title).put("systemUpdateGroup", "").put("serverId", "").put("fallbackRegionNames", JSONArray())
            .put("settings", JSONObject().put("nanoVersion", "V3;WebrtcTransport.dll").put("enableOptionalDataCollection", false).put("enableTextToSpeech", false).put("highContrast", 0).put("locale", Locale.getDefault().toLanguageTag())
                .put("useIceConnection", false).put("timezoneOffsetMinutes", TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000).put("sdkType", "web").put("osName", os)))
        // Windows gets the largest picture. Some games are not streamed to it, but to televisions or phones.
        var os = "windows"; var r = play(os)
        for (other in listOf("tizen", "android")) if (r.code == 400 && "DeviceTypeNotAllowed" in r.body) { os = other; r = play(other) }
        if (r.code == 400 && "DeviceTypeNotAllowed" in r.body) throw Problem("Microsoft streams this game to consoles only")
        val path = r.orProblem().json.optString("sessionPath").trim('/').ifEmpty { throw Problem(ODD) }
        console = Console(base, t.token, path, os)
        try { wait(title, t, base, say, going) } catch (e: Exception) { stop(); throw e }
    }

    private fun wait(title: String, t: Ticket, base: String, say: (String) -> Unit, going: () -> Boolean) {
        val began = System.currentTimeMillis(); var known = false; var queue: Long? = null
        while (true) {
            if (!going()) throw Problem("Stopped")
            if (System.currentTimeMillis() - began > 45 * 60_000) throw Problem("Xbox does not answer right now")
            when (console("GET", "state").orProblem().json.optString("state")) {
                "Provisioned" -> return
                "Failed" -> throw Problem("The console could not start the game")
                "ReadyToConnect" -> if (!known) { known = true; console("POST", "connect", JSONObject().put("userToken", Account.transfer())).orProblem() }
                "WaitingForResources" -> {
                    val all = queue ?: (runCatching { ask(base, t.token, "windows", "GET", "/v1/waittime/$title") }.getOrNull()?.takeIf { it.good }?.json?.optLong("estimatedTotalWaitTimeInSeconds") ?: 0L).also { queue = it }
                    val minutes = (all - (System.currentTimeMillis() - began) / 1000 + 59) / 60
                    say(if (minutes > 0) "In the queue, about $minutes min" else "In the queue…")
                }
                else -> say("The console starts the game…")
            }
            Thread.sleep(1000)
        }
    }

    private fun console(method: String, what: String, body: JSONObject? = null): Reply {
        val c = console ?: throw Problem("Stopped")
        return ask(c.base, c.token, c.os, method, if (what.isEmpty()) "/${c.path}" else "/${c.path}/$what", body)
    }

    /** Hands something to the console and waits for what it says to that. */
    private fun exchange(what: String, body: JSONObject): String {
        console("POST", what, body).orProblem()
        repeat(60) {
            val r = console("GET", what)
            if (r.code != 204) return r.orProblem().json.optString("exchangeResponse").ifEmpty { throw Problem(ODD) }
            Thread.sleep(500)
        }
        throw Problem("The console does not answer")
    }

    /** What the connection asks for: "stream_offer" and "stream_paths". */
    fun ask(what: String, args: JSONObject): Any? = when (what) {
        "stream_offer" -> {
            fun v(a: Int, b: Int) = JSONObject().put("minVersion", a).put("maxVersion", b)
            val a = JSONObject(exchange("sdp", JSONObject().put("messageType", "offer").put("sdp", args.getString("sdp")).put("requestId", "1").put("configuration", JSONObject()
                .put("chatConfiguration", JSONObject().put("bytesPerSample", 2).put("expectedClipDurationMs", 20).put("format", JSONObject().put("codec", "opus").put("container", "webm")).put("numChannels", 1).put("sampleFrequencyHz", 24000))
                .put("chat", v(1, 1)).put("control", v(1, 3)).put("input", v(1, 9)).put("message", v(1, 1)).put("reliableinput", v(9, 9)).put("unreliableinput", v(9, 9)))))
            if (a.optString("status", "success") != "success") throw Problem("The console refused the connection")
            a.optString("sdp").ifEmpty { throw Problem(ODD) }
        }
        "stream_paths" -> {
            val ours = args.getJSONArray("paths")
            // Each one is a text of its own.
            val theirs = JSONArray(exchange("ice", JSONObject().put("candidates", JSONArray((0 until ours.length()).map { ours.get(it).toString() }))))
            JSONArray(theirs.objects().flatMap(::paths))
        }
        else -> null
    }

    fun alive() { console("POST", "keepalive", JSONObject()) }
    fun stop() { if (console != null) runCatching { console("DELETE", "") }; console = null }

    /** One way to the console, and before it the plain address that hides in an address of Teredo. */
    internal fun paths(c: JSONObject): List<JSONObject> {
        val line = c.optString("candidate").removePrefix("a=")
        if (line.isEmpty() || line == "end-of-candidates") return emptyList()
        fun one(l: String) = JSONObject().put("line", l).put("mid", c.optString("sdpMid").ifEmpty { "0" }).put("index", c.optInt("sdpMLineIndex"))
        val out = ArrayList<JSONObject>()
        line.split(' ').getOrNull(4)?.takeIf { it.startsWith("2001:") }?.let { runCatching { InetAddress.getByName(it) as Inet6Address }.getOrNull()?.address }?.takeIf { it[2].toInt() == 0 && it[3].toInt() == 0 }?.let { ip ->
            fun b(i: Int) = ip[i].toInt().inv() and 0xff
            val host = "${b(12)}.${b(13)}.${b(14)}.${b(15)}"
            for ((n, p) in listOf(10 to 9002, 11 to (b(10) shl 8 or b(11)))) out += one("candidate:$n 1 UDP 1 $host $p typ host ")
        }
        return out + one(line)
    }
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
