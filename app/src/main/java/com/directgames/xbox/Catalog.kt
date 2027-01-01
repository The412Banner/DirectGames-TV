package com.directgames.xbox

import com.directgames.core.Net
import com.directgames.core.Paths
import com.directgames.core.Problem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** A game that can be streamed. [stream]: its name there. */
data class XboxGame(val stream: String, val product: String, val name: String, val cover: String?, val wide: String?, val own: Boolean, val pass: Boolean) {
    fun toJson(): JSONObject = JSONObject().put("stream", stream).put("product", product).put("name", name).put("cover", cover).put("wide", wide).put("own", own).put("pass", pass)
    companion object {
        private fun text(o: JSONObject, k: String) = if (o.isNull(k)) null else o.optString(k).ifEmpty { null }
        fun from(o: JSONObject) = XboxGame(o.getString("stream"), o.getString("product"), o.getString("name"), text(o, "cover"), text(o, "wide"), o.optBoolean("own"), o.optBoolean("pass"))
    }
}

/** Which games the account may stream, with the names and pictures of Microsoft's public catalog. From DirectGames (shop/xbox/catalog.rs). */
object Catalog {
    private const val PRODUCTS = "https://displaycatalog.mp.microsoft.com/v7.0/products"
    /** Game Pass' games for streaming, by the number Better xCloud (redphx, MIT) knows the list by. */
    private const val PASS = "https://catalog.gamepass.com/sigls/v2?id=29a81209-df6f-41fd-a528-2ae6b91f719c"

    class Shelf(val games: List<XboxGame>, val recent: List<String>, val at: Long)
    private val file get() = File(Paths.files, "xbox.json")
    fun isId(s: String) = s.length == 12 && s.all { it in 'A'..'Z' || it in '0'..'9' }

    /** As it was last read; null when it never was. */
    fun kept(): Shelf? = runCatching { JSONObject(file.readText()).let { o -> Shelf(o.getJSONArray("games").objects().map(XboxGame::from), o.getJSONArray("recent").let { a -> (0 until a.length()).map(a::getString) }, o.getLong("at")) } }.getOrNull()
    fun forget() { file.delete() }

    fun read(progress: (Int, Int) -> Unit = { _, _ -> }): Shelf {
        val (language, market) = Locale.getDefault().let { l -> (l.language.ifEmpty { "en" } + "-" + l.country.ifEmpty { "US" }) to l.country.ifEmpty { "US" } }
        val titles = Cloud.titles().distinctBy { it.product }
        if (titles.isEmpty()) throw Problem("Xbox has no games for this account")
        val pass = if (Cloud.hasPass()) runCatching { JSONArray(Net.get("$PASS&language=en-us&market=$market").body).objects().map { it.optString("id").uppercase() }.filter(::isId).toSet() }.getOrDefault(emptySet()) else emptySet()
        // Who has Game Pass is said to own its games, too.
        val mine = titles.filter { it.own || it.product in pass }
        // What is known already is not asked for again.
        val known = kept()?.games.orEmpty().associateBy { it.product }
        val ask = mine.filter { known[it.product] == null }.map { it.product }.chunked(20)
        val found = HashMap<String, Triple<String, String?, String?>>()
        val done = java.util.concurrent.atomic.AtomicInteger()
        val workers = Executors.newFixedThreadPool(3)
        try {
            ask.map { b -> workers.submit(Callable { products(b, market, language).also { progress(done.incrementAndGet(), ask.size) } }) }.forEach { f -> found += f.get() }
        } catch (e: java.util.concurrent.ExecutionException) { throw e.cause as? java.io.IOException ?: Problem("The catalog could not be read") } finally { workers.shutdownNow() }
        val games = mine.mapNotNull { t ->
            val k = known[t.product]; val n = found[t.product]
            if (k == null && n == null) null else XboxGame(t.id, t.product, n?.first ?: k!!.name, if (n != null) n.second else k!!.cover, if (n != null) n.third else k!!.wide, t.own && t.product !in pass, t.product in pass)
        }.let(::editions).sortedBy { it.name.lowercase() }
        val here = games.associateBy { it.stream }
        val recent = Cloud.recent().mapNotNull { r -> (here[r.id] ?: games.firstOrNull { it.product == r.product })?.stream }.distinct()
        val s = Shelf(games, recent, System.currentTimeMillis())
        val next = File(file.path + ".new")
        next.writeText(JSONObject().put("games", JSONArray(games.map { it.toJson() })).put("recent", JSONArray(recent)).put("at", s.at).toString())
        next.renameTo(file)
        return s
    }

    /** Microsoft lists editions of a game apart. One of each name is enough, the user's own first. */
    internal fun editions(all: List<XboxGame>): List<XboxGame> = all.groupBy { it.name.lowercase().filter(Char::isLetterOrDigit) }.values.map { same -> (same.firstOrNull { it.own } ?: same[0]).copy(pass = same.any { it.pass }) }

    private fun products(ids: List<String>, market: String, language: String): Map<String, Triple<String, String?, String?>> {
        val r = Net.get("$PRODUCTS?bigIds=${ids.joinToString(",")}&market=$market&languages=$language,${language.substringBefore('-')},en-us,neutral")
        if (!r.good) throw Problem("The catalog could not be read")
        return r.json.optJSONArray("Products").objects().mapNotNull { p ->
            val t = p.optJSONArray("LocalizedProperties")?.optJSONObject(0) ?: return@mapNotNull null
            val name = t.optString("ProductTitle").trim().ifEmpty { return@mapNotNull null }
            val pictures = t.optJSONArray("Images").objects()
            fun picture(vararg kinds: String, size: String) = kinds.firstNotNullOfOrNull { k -> pictures.firstOrNull { it.optString("ImagePurpose") == k }?.optString("Uri") }
                ?.let { if (it.startsWith("//")) "https:$it" else it }?.takeIf { it.startsWith("https://store-images.") }?.let { "$it?q=85&$size" }
            p.optString("ProductId").uppercase() to Triple(name, picture("Poster", "TitledPoster", "BrandedKeyArt", "BoxArt", size = "w=300"), picture("SuperHeroArt", "Hero", "TitledHeroArt", size = "w=1280"))
        }.toMap()
    }
}
