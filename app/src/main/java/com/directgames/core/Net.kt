package com.directgames.core

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Something did not work; the message is for the user. */
open class Problem(message: String) : IOException(message)

class Reply(val code: Int, val body: String) {
    val good get() = code in 200..299
    val json: JSONObject get() = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
}

/** Requests, never on the main thread. Nothing of them is written to a log: they carry the account. */
object Net {
    fun send(method: String, url: String, headers: Map<String, String> = emptyMap(), body: String? = null, patience: Int = 30_000): Reply {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = 15_000; c.readTimeout = patience; c.useCaches = false
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null) { val b = body.toByteArray(); c.doOutput = true; c.setFixedLengthStreamingMode(b.size); c.outputStream.use { it.write(b) } }
            val code = c.responseCode
            return Reply(code, (if (code < 400) c.inputStream else c.errorStream)?.use { it.reader().readText() }.orEmpty())
        } catch (e: java.net.UnknownHostException) { throw Problem("No internet connection")
        } catch (e: java.net.SocketTimeoutException) { throw Problem("The server does not answer")
        } finally { c.disconnect() }
    }
    fun get(url: String, headers: Map<String, String> = emptyMap()) = send("GET", url, headers)
    fun form(url: String, vararg fields: Pair<String, String>) = send("POST", url, mapOf("Content-Type" to "application/x-www-form-urlencoded", "Cache-Control" to "no-store"), fields.joinToString("&") { "${it.first}=${enc(it.second)}" })
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
