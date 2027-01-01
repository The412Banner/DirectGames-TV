package com.directgames.beam

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.directgames.beam.Wire.text
import com.directgames.core.Box
import com.directgames.play.BeamActivity
import com.directgames.play.GameScreen
import com.directgames.play.PadState
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import com.directgames.core.Settings as Kept

/**
 * This television in the home network, while the app is in front: it says that it is here, takes a game from a
 * device, and lets other devices join with their controllers or watch. A game for an old console has a process of
 * its own; the one in front listens.
 */
object Hub {
    class Device(val id: String, val name: String)
    private class Guest(val at: InetSocketAddress, val id: String, val name: String) { @Volatile var wants = 0; @Volatile var seen = 0L; @Volatile var told = false; val key get() = "device:$id" }

    var name by mutableStateOf(""); private set
    /** The user is asked whether this device may come in. */
    var asks by mutableStateOf<Device?>(null)
    var problem by mutableStateOf<String?>(null)
    /** Devices whose next game comes here. */
    var linked by mutableStateOf<List<String>>(emptyList()); private set
    private val links = ConcurrentHashMap<String, Pair<String, Long>>()
    /** Who plays or watches from another device. */
    var guests by mutableStateOf<List<String>>(emptyList()); private set

    @Volatile var screen: GameScreen? = null
    @Volatile var receiver: Receiver? = null; private set
    @Volatile var hello: Hello? = null; private set
    private var from: InetSocketAddress? = null
    /** As it came, for those who come later. */
    private var greeting = ByteArray(0)
    private val others = ConcurrentHashMap<InetSocketAddress, Guest>()
    private var socket: DatagramSocket? = null
    private var number = ""
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    /** The device whose game is not wanted any more for a moment, as its last packets still come. */
    private var left: InetSocketAddress? = null
    private var leftAt = 0L
    private var inFront = 0

    fun start(c: Context) {
        inFront++
        if (socket != null) return
        val app = c.applicationContext
        name = Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)?.ifEmpty { null } ?: Box.name
        number = Kept.number { UUID.randomUUID().toString().take(8) }
        val s = runCatching { DatagramSocket(null).apply { reuseAddress = true; runCatching { receiveBufferSize = 4 shl 20; sendBufferSize = 2 shl 20; trafficClass = 0xb8 }; bind(InetSocketAddress(Wire.PORT)) } }.onFailure { android.util.Log.w("beam", it) }.getOrNull() ?: return
        socket = s; last = s
        thread(name = "hub", priority = Thread.MAX_PRIORITY) { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY); hear(app, s) }
        ui.post(sweep)
    }
    fun stop() {
        if (--inFront > 0) return
        inFront = 0; ui.removeCallbacks(sweep)
        receiver?.close(); source?.stop(); source = null
        // The last words are still on their way.
        socket?.let { s -> socket = null; thread { Thread.sleep(150); s.close() } }; others.clear(); links.clear(); linked = emptyList(); guests = emptyList(); asks = null
    }

    private fun send(to: InetSocketAddress, b: ByteArray, n: Int = b.size) { runCatching { (socket ?: last)?.send(DatagramPacket(b, n, to)) } }
    private var last: DatagramSocket? = null

    private fun hear(c: Context, s: DatagramSocket) {
        val a = ByteArray(2048); val p = DatagramPacket(a, a.size)
        while (!s.isClosed) {
            p.length = a.size
            try { s.receive(p) } catch (e: Exception) { if (!s.isClosed) Thread.sleep(5); continue }
            if (!p.address.isSiteLocalAddress || p.length == 0) continue
            val who = p.socketAddress as InetSocketAddress
            val kind = a[0].toInt(); val b = ByteBuffer.wrap(a, 1, p.length - 1)
            runCatching {
                if (who == from) {
                    // Who watches gets the same video; nothing is made anew for it.
                    if (kind == Wire.VIDEO || kind == Wire.SOUND || kind == Wire.TIME_IS || kind == Wire.BYE) for (g in others.values) if (g.wants and Wire.WATCH != 0) send(g.at, a, p.length)
                    if (kind == Wire.HELLO) { if (receiver != null) send(who, byteArrayOf(Wire.READY.toByte())) } else if (kind == Wire.NUMBERS) { val on = b.get().toInt() == 1; ui.post { Kept.numbers(on) } } else receiver?.take(kind, b)
                } else when (kind) {
                    Wire.WHO -> if (b.int == Wire.VERSION) here(who)
                    Wire.HELLO -> greet(c, who, a.copyOf(p.length))
                    Wire.JOIN -> join(who, b)
                    Wire.LINK -> { val id = b.text(); val n = b.text(); if (allowed(who, id, n)) links[id] = n to System.currentTimeMillis() }
                    Wire.PAD -> others[who]?.takeIf { it.wants and Wire.PLAY != 0 }?.let { pad(it, b) }
                    Wire.AGAIN, Wire.WHOLE, Wire.TIME -> if (others[who]?.let { it.wants and Wire.WATCH != 0 } == true) from.let { f -> if (f != null) send(f, a, p.length) else own(who, kind, b) }
                    Wire.ASSIGN -> if (others[who] != null) { val key = b.text(); val n = b.get().toInt(); if (n in -1..3) ui.post { screen?.assign(key, n) } }
                    Wire.LOOK -> if (b.text() in Kept.allowed) look(who)
                    Wire.BYE -> others.remove(who)?.let(::gone)
                }
            }.onFailure { android.util.Log.w("beam", it) }
        }
    }

    private fun state() = when { receiver != null -> Wire.SHOWS; screen != null -> Wire.PLAYS; else -> Wire.READY_FOR_MORE }
    private fun game() = if (receiver != null) hello?.game.orEmpty() else screen?.title.orEmpty()
    private fun here(to: InetSocketAddress) { val b = Wire.packet(Wire.HERE, 800).put(state().toByte()).text(name).text(number).text(game()); send(to, b.array(), b.position()) }

    private fun allowed(to: InetSocketAddress, id: String, name: String): Boolean {
        if (id in Kept.allowed) return true
        send(to, byteArrayOf(Wire.ASKS.toByte()))
        if (asks?.id != id && id !in refused) ui.post { asks = Device(id, name) }
        return false
    }
    private val refused = HashSet<String>()
    fun answer(yes: Boolean) { val d = asks ?: return; asks = null; if (yes) Kept.allow(d.id) else refused += d.id }

    // ---- a game from a device

    private fun greet(c: Context, who: InetSocketAddress, whole: ByteArray) {
        // One at a time, and not over a game that is played here.
        if (receiver != null || screen != null || who == left && System.currentTimeMillis() - leftAt < 3000) return
        val h = Hello.read(ByteBuffer.wrap(whole, 1, whole.size - 1)) ?: return
        if (h.head.isEmpty() || !allowed(who, h.id, h.name)) return
        val r = Receiver(c, { b, n -> send(who, b, n) }, object : Receiver.Told {
            private val s get() = screen as? BeamActivity
            override fun shows() { s?.shows() }
            override fun rumble(n: Int, strong: Int, weak: Int, ms: Int) { if (n < 8) screen?.shake(n, strong, weak, ms) }
            override fun players(all: List<Seat>) { s?.players(all) }
            override fun menu() { s?.ownMenu() }
            override fun times(t: Times) { android.util.Log.i("beam", "$t"); s?.times(t) }
            override fun over(why: String?) { left = from; leftAt = System.currentTimeMillis(); receiver = null; from = null; problem = why; s?.over(why) }
        })
        if (!r.hello(h)) { r.close(); return }
        hello = h; greeting = whole; from = who; receiver = r; problem = null
        for (g in others.values) g.told = false
        BeamActivity.open(c)
    }

    // ---- others who play along or watch

    private fun join(who: InetSocketAddress, b: ByteBuffer) {
        if (b.int != Wire.VERSION) return
        val id = b.text(); val name = b.text(); val wants = b.get().toInt()
        if (!allowed(who, id, name)) return
        val g = others.getOrPut(who) { Guest(who, id, name) }
        g.seen = System.currentTimeMillis(); g.wants = wants
        val own = if (receiver == null) screen?.source else null
        val picture = receiver != null || own != null
        val seats = screen?.seats.orEmpty()
        val o = Wire.packet(Wire.JOINED, 300).put((seats.firstOrNull { it.key == g.key }?.player?.plus(1) ?: 0).toByte()).put(if (picture) 1 else 0).text(game()); send(who, o.array(), o.position())
        if (seats.isNotEmpty()) send(who, byteArrayOf(Wire.PLAYERS.toByte()) + Seat.write(seats))
        if (own != null) ui.post { films() }
        val first = if (receiver != null) greeting else own?.hello
        if (first != null && wants and Wire.WATCH != 0 && !g.told) { g.told = true; send(who, first); own?.whole() }
        list()
    }
    /** The television's own game is filmed while somebody watches. */
    private var source: Source? = null
    private fun films() {
        val want = screen?.source.takeIf { receiver == null && others.values.any { it.wants and Wire.WATCH != 0 } }
        if (source === want) { want?.start(); return }
        source?.let { old -> old.stop(); val bye = byteArrayOf(Wire.BYE.toByte()); thread { for (g in others.values) if (g.told) { g.told = false; send(g.at, bye) } } }
        source = want; want?.start()
    }
    fun cast(a: ByteArray) { for (g in others.values) if (g.told && g.wants and Wire.WATCH != 0) send(g.at, a) }
    private fun own(who: InetSocketAddress, kind: Int, b: ByteBuffer) {
        val s = source ?: return
        when (kind) { Wire.AGAIN -> s.again(b).forEach { send(who, it) }; Wire.WHOLE -> s.whole(); Wire.TIME -> send(who, Wire.packet(Wire.TIME_IS, 17).putLong(b.long).putLong(Wire.now()).array()) }
    }

    // ---- what is shown, small

    private var lookAt = 0L
    private var looks = 0
    private fun look(who: InetSocketAddress) {
        val now = System.currentTimeMillis()
        fun hand(n: Int, jpeg: ByteArray) { val parts = (jpeg.size + Wire.PART - 1) / Wire.PART; if (parts in 1..120) for (p in 0 until parts) { val from = p * Wire.PART; val k = minOf(Wire.PART, jpeg.size - from); send(who, Wire.packet(Wire.LOOKS, 4 + k).put(n.toByte()).put(p.toByte()).put(parts.toByte()).put(jpeg, from, k).array()) } }
        if (now - lookAt < 700) { if (pictured.second.isNotEmpty()) hand(pictured.first, pictured.second); return }
        lookAt = now
        ui.post { screen?.small { jpeg -> thread { pictured = (++looks and 0x7f) to jpeg; hand(pictured.first, jpeg) } } }
    }
    @Volatile private var pictured = 0 to ByteArray(0)

    private fun list() { val all = others.values.map { it.name }.sorted(); if (all != guests) ui.post { guests = all } }
    private fun gone(g: Guest) { ui.post { screen?.far(g.key, g.name, null) { _, _, _ -> }; films() }; list() }
    private fun pad(g: Guest, b: ByteBuffer) {
        b.get(); b.int
        val s = PadState(b.int, b.get().toInt(), FloatArray(6) { b.short / 32767f })
        ui.post { screen?.far(g.key, g.name, s) { strong, weak, ms -> val o = Wire.packet(Wire.RUMBLE, 8).put(0).putShort(strong.toShort()).putShort(weak.toShort()).putShort(ms.coerceAtMost(30_000).toShort()); thread { send(g.at, o.array()) } } }
    }
    private val sweep = object : Runnable { override fun run() { val now = System.currentTimeMillis(); others.values.filter { now - it.seen > 5000 }.forEach { others.remove(it.at); gone(it) }; films(); links.entries.removeAll { now - it.value.second > 5000 }; links.values.map { it.first }.sorted().let { if (it != linked) linked = it }; ui.postDelayed(this, 1000) } }
}
