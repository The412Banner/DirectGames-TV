package com.directgames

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
    @Test fun `folders and names`() {
        assertEquals("snes", Consoles.named("Super Nintendo")?.id)
        assertEquals("The Legend of Zelda: Link's Awakening", Titles.tidy("Legend of Zelda, The - Link's Awakening (USA)"))
        for (c in Consoles.all) for (e in c.cores) assertTrue("${c.id} $e", e in Consoles.cores)
    }
}
