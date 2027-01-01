package com.directgames

import com.directgames.core.Updates
import com.directgames.play.FrameTimes
import com.directgames.play.Stream
import com.directgames.retro.Consoles
import com.directgames.retro.Titles
import com.directgames.xbox.Catalog
import com.directgames.xbox.Cloud
import com.directgames.xbox.XboxGame
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private fun game(name: String, own: Boolean, pass: Boolean) = XboxGame(name, "P$name", name, null, null, own, pass)

    @Test fun `editions of one name are one game, the user's own first`() {
        val all = Catalog.editions(listOf(game("Halo Infinite", false, true), game("HALO: Infinite", true, false), game("Hades", false, true)))
        assertEquals(2, all.size); assertTrue(all[0].own && all[0].pass)
    }
    @Test fun `a game comes back from its file as it was`() { val g = game("Hades", true, false).copy(cover = "https://a/b"); assertEquals(g, XboxGame.from(JSONObject(g.toJson().toString()))) }

    @Test fun `the plain address inside one of Teredo comes first`() {
        val c = JSONObject().put("candidate", "a=candidate:1 1 UDP 100 2001:0:4136:e378:8000:63bf:3fff:fdd2 9002 typ host").put("sdpMid", "0").put("sdpMLineIndex", "0")
        val all = Cloud.paths(c)
        assertEquals(3, all.size)
        assertEquals("candidate:10 1 UDP 1 192.0.2.45 9002 typ host ", all[0].getString("line"))
        assertEquals("candidate:11 1 UDP 1 192.0.2.45 40000 typ host ", all[1].getString("line"))
        assertTrue(Cloud.paths(JSONObject().put("candidate", "a=end-of-candidates")).isEmpty())
    }
    @Test fun `buttons by the console's bits`() { assertEquals(16 or 256, Stream.buttons(1, 1)); assertEquals(8 or 4, Stream.buttons(3 shl 6, 0)) }
    @Test fun `pictures of the last second`() { val t = FrameTimes(); for (i in 0..120) t.add(i * 16_666_667L); assertEquals(60f, t.fps(120 * 16_666_667L), 0.5f) }
    @Test fun `versions by their numbers`() { assertTrue(Updates.newer("0.10", "0.9.9")); assertTrue(!Updates.newer("0.7.0", "0.7")); assertTrue(!Updates.newer("0.6.1", "0.7.0")) }
    @Test fun `the newest finished release and what the ones before brought`() {
        fun r(tag: String, text: String, pre: Boolean = false, sum: String = "sha256:AB") = """{"tag_name":"$tag","prerelease":$pre,"body":"$text","assets":[{"name":"DirectGames-TV-${tag.drop(1)}.apk","size":9,"digest":"$sum","browser_download_url":"https://x/y"}]}"""
        val all = "[${r("v0.9.0", "", true)},${r("v0.7.1", "Hello\\n## Highlights\\n- **One** [two](https://x)\\n\\n## More\\n- no")},${r("v0.10.0", "## Highlights\\n- Ten")},${r("v0.11.0", "", sum = "")},${r("parts-1", "")}]"
        val n = Updates.read(all, "0.7.0")!!
        assertEquals("0.10.0", n.version); assertEquals("ab", n.sum)
        assertEquals(listOf("0.10.0" to listOf("Ten"), "0.7.1" to listOf("One two")), n.news)
        assertEquals(null, Updates.read(all, "0.10.0"))
    }
    @Test fun `folders and names`() {
        assertEquals("snes", Consoles.named("Super Nintendo")?.id)
        assertEquals("The Legend of Zelda: Link's Awakening", Titles.tidy("Legend of Zelda, The - Link's Awakening (USA)"))
        for (c in Consoles.all) for (e in c.cores) assertTrue("${c.id} $e", e in Consoles.cores)
        assertEquals(59, Consoles.all.map { it.id }.toSet().size); assertEquals(Consoles.all.map { it.id }.toSet() - "arcade", Consoles.years.keys)
        // No folder name belongs to two consoles.
        val names = Consoles.all.flatMap { it.folders }; assertEquals(names.size, names.toSet().size)
        assertEquals("amiga", Consoles.named("Commodore - Amiga")?.id); assertEquals("neogeocd", Consoles.named("Neo Geo CD")?.id); assertEquals("gameandwatch", Consoles.named("Game & Watch")?.id)
    }
}
