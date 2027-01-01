package com.directgames.xbox

import com.directgames.core.Net
import com.directgames.core.Problem
import com.directgames.core.Reply
import org.json.JSONArray
import org.json.JSONObject

/** Nobody is signed in, or Microsoft wants to see the user again. */
class SignedOut : Problem("Sign in to Xbox again")

/**
 * The user's Microsoft account. Signing in happens on another device: the television shows a code, and the
 * password never comes near this app. The requests are as xal-node by unknownskl (MIT) makes them.
 */
object Account {
    private const val CLIENT = "1f907974-e22b-4810-a9de-d9647380c97e"
    private const val TOKENS = "https://login.microsoftonline.com/consumers/oauth2/v2.0/"
    private const val SCOPE = "xboxlive.signin openid profile offline_access"
    private val vault = Vault("xbox")

    class Code(val text: String, val page: String, internal val secret: String, val seconds: Int, val interval: Int) {
        /** Opens the page with the code filled in. */
        val link get() = "$page?otc=$text"
    }

    val name: String? get() = vault.read().let { v -> if (v.optString("refresh").isEmpty()) null else v.optString("name").ifEmpty { "Signed in" } }

    fun begin(): Code {
        val r = Net.form(TOKENS + "devicecode", "client_id" to CLIENT, "scope" to SCOPE)
        val o = r.json
        if (!r.good || o.optString("user_code").isEmpty()) throw Problem("Microsoft does not answer right now")
        return Code(o.getString("user_code"), o.getString("verification_uri"), o.getString("device_code"), o.optInt("expires_in", 900), o.optInt("interval", 5).coerceAtLeast(1))
    }

    enum class Step { WAITING, SLOWER, DONE }
    /** Asks whether the code has been entered. */
    fun poll(c: Code): Step {
        val r = Net.form(TOKENS + "token", "grant_type" to "urn:ietf:params:oauth:grant-type:device_code", "client_id" to CLIENT, "device_code" to c.secret)
        if (r.good) {
            keep(r.json)
            // Without the player's profile nothing else works; better said now than at the first game.
            try { val o = right("http://xboxlive.com"); vault.write(vault.read().put("name", o.claims.optString("gtg"))) } catch (e: Exception) { signOut(); throw e }
            return Step.DONE
        }
        return when (r.json.optString("error")) {
            "authorization_pending" -> Step.WAITING
            "slow_down" -> Step.SLOWER
            "authorization_declined", "access_denied" -> throw Problem("The sign-in was refused")
            "expired_token", "code_expired", "bad_verification_code" -> throw Problem("The code has run out")
            else -> if (r.code >= 500) Step.WAITING else throw Problem("Signing in did not work (${r.code})")
        }
    }

    fun signOut() { vault.write(JSONObject()); user = null }

    private fun keep(o: JSONObject) {
        val v = vault.read()
        o.optString("refresh_token").ifEmpty { null }?.let { v.put("refresh", it) }
        v.put("access", o.optString("access_token")).put("until", System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000)
        vault.write(v)
    }

    @Synchronized private fun access(): String {
        val v = vault.read()
        val refresh = v.optString("refresh").ifEmpty { throw SignedOut() }
        if (v.optLong("until") - 120_000 > System.currentTimeMillis()) v.optString("access").ifEmpty { null }?.let { return it }
        val r = Net.form(TOKENS + "token", "client_id" to CLIENT, "grant_type" to "refresh_token", "refresh_token" to refresh, "scope" to SCOPE)
        if (!r.good) { if (r.json.optString("error") == "invalid_grant") { signOut(); throw SignedOut() }; throw Problem("Microsoft does not answer right now") }
        keep(r.json)
        return r.json.getString("access_token")
    }

    private class Kept(val token: String, val claims: JSONObject, val until: Long) { val good get() = until - 120_000 > System.currentTimeMillis() }
    class Right(val token: String, val claims: JSONObject) { /** As Xbox's own services want it. */ val header get() = "XBL3.0 x=${claims.optString("uhs")};$token" }
    private var user: Kept? = null

    private fun xbox(url: String, body: JSONObject): Reply = Net.send("POST", url, mapOf("x-xbl-contract-version" to "1", "Content-Type" to "application/json", "Accept" to "application/json", "Cache-Control" to "no-cache", "Origin" to "https://www.xbox.com", "Referer" to "https://www.xbox.com/"), body.toString())
    private fun claims(o: JSONObject) = o.optJSONObject("DisplayClaims")?.optJSONArray("xui")?.optJSONObject(0) ?: JSONObject()
    private fun time(s: String): Long = runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrDefault(System.currentTimeMillis() + 3_600_000)

    /** The right to use one of Xbox's services. */
    @Synchronized fun right(service: String): Right {
        val u = user?.takeIf { it.good } ?: run {
            val r = xbox("https://user.auth.xboxlive.com/user/authenticate", JSONObject().put("RelyingParty", "http://auth.xboxlive.com").put("TokenType", "JWT")
                .put("Properties", JSONObject().put("AuthMethod", "RPS").put("SiteName", "user.auth.xboxlive.com").put("RpsTicket", "d=" + access())))
            if (!r.good) throw if (r.code == 401) SignedOut() else Problem("Xbox does not answer right now")
            Kept(r.json.getString("Token"), claims(r.json), time(r.json.optString("NotAfter"))).also { user = it }
        }
        val r = xbox("https://xsts.auth.xboxlive.com/xsts/authorize", JSONObject().put("RelyingParty", service).put("TokenType", "JWT").put("Properties", JSONObject().put("SandboxId", "RETAIL").put("UserTokens", JSONArray().put(u.token))))
        if (!r.good) throw Problem(when (r.json.optLong("XErr")) {
            2148916233L -> "This account has no Xbox profile yet. Make one at xbox.com"
            2148916235L -> "Xbox is not offered in this account's country"
            2148916236L, 2148916237L -> "This account must confirm its age at xbox.com"
            2148916238L -> "A child's account must be in a family group first"
            else -> "Xbox refused the sign-in (${r.code})"
        })
        return Right(r.json.getString("Token"), claims(r.json))
    }

    /** What a console in the cloud wants to see before it lets the user in. */
    fun transfer(): String {
        access()
        val r = Net.form("https://login.live.com/oauth20_token.srf", "client_id" to CLIENT, "scope" to "service::http://Passport.NET/purpose::PURPOSE_XBOX_CLOUD_CONSOLE_TRANSFER_TOKEN", "grant_type" to "refresh_token", "refresh_token" to vault.read().optString("refresh"))
        return r.json.optString("access_token").takeIf { r.good && it.isNotEmpty() } ?: throw Problem("Microsoft did not let the console in")
    }
}
