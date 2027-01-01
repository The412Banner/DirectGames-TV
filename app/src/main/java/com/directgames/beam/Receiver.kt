package com.directgames.beam

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Surface
import com.directgames.beam.Wire.text
import com.directgames.play.Pads
import java.nio.ByteBuffer
import java.util.TreeMap
import kotlin.concurrent.thread

/**
 * Takes picture and sound of a game that runs on another device, shows them, and sends the controllers there. Its
 * packets come through [take] and go through [post]. The same file is in DirectGames and in DirectGames-TV.
 */
class Receiver(context: Context, private val post: (ByteArray, Int) -> Unit, private val told: Told) : Pads.Way {
    interface Told {
        /** The first picture is there. */
        fun shows()
        fun rumble(n: Int, strong: Int, weak: Int, ms: Int)
        fun times(t: Times)
        fun over(why: String?)
        fun players(all: List<Seat>) {}
        fun menu() {}
    }

    private val wifi = lock(context)
    private val worker = HandlerThread("beam-decode", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val hand = Handler(worker.looper)

    @Volatile private var open = true
    @Volatile private var heardAt = Wire.now()
    private var format: MediaFormat? = null
    private var codec: MediaCodec? = null
    private var surface: Surface? = null

    init { wifi?.acquire(); thread(name = "beam-asks") { ask() } }

    private fun send(b: ByteArray, n: Int = b.size) { if (open) runCatching { post(b, n) } }

    // ---- what comes

    /** What is shown, as the device said in its HELLO, after the kind. False: not understood. */
    fun hello(h: Hello): Boolean {
        if (h.width !in 64..4096 || h.height !in 64..4096 || !h.mime.startsWith("video/")) return false
        format = MediaFormat.createVideoFormat(h.mime, h.width, h.height).apply {
            // Some videos bring it along in each whole picture.
            if (h.head.isNotEmpty()) setByteBuffer("csd-0", ByteBuffer.wrap(h.head))
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709); setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }
        android.util.Log.i("beam", "${h.name} sends ${h.mime} ${h.width}x${h.height}")
        hand.post { begin() }
        return true
    }

    /** One packet of the device, after its kind. */
    fun take(kind: Int, b: ByteBuffer) { heardAt = Wire.now(); runCatching { heard(kind, b, heardAt) }.onFailure { android.util.Log.w("beam", it) } }

    private fun heard(kind: Int, b: ByteBuffer, at: Long) {
        when (kind) {
            Wire.HELLO -> if (codec != null) send(byteArrayOf(Wire.READY.toByte()))
            Wire.VIDEO -> part(b, at)
            // Another one's question, where several watch.
            Wire.TIME_IS -> { val t = b.long; if (synchronized(asked) { asked.remove(t) }) clock(at - t, b.long - (t + at) / 2) }
            Wire.SOUND -> sound.take(b)
            Wire.PLAYERS -> told.players(Seat.read(b))
            Wire.MENU -> told.menu()
            Wire.RUMBLE -> told.rumble(b.get().toInt(), b.short.toInt() and 0xffff, b.short.toInt() and 0xffff, b.short.toInt() and 0xffff)
            Wire.BYE -> close(null)
        }
    }

    // ---- the other one's clock: the quickest answer of the last ones tells it best

    private val sound = Loud()
    private val asked = HashSet<Long>()
    private val clocks = ArrayDeque<Pair<Long, Long>>()
    /** Its time less ours. */
    @Volatile private var ahead = 0L
    @Volatile private var trip = 0L
    private fun clock(trip: Long, ahead: Long) { clocks.addLast(trip to ahead); if (clocks.size > 40) clocks.removeFirst(); this.ahead = clocks.minByOrNull { it.first }!!.second; this.trip = clocks.map { it.first }.sorted()[clocks.size / 2] }

    // ---- pictures from their parts, in their order

    private class Picture(val parts: Array<ByteArray?>, val whole: Boolean, val made: Long, val packed: Long, val began: Long) { var left = parts.size; var last = began; var asked = 0L }
    private val pictures = TreeMap<Int, Picture>()
    /** Of these nothing has come at all: since when, and when they were last asked for. */
    private class Gap(val began: Long) { var asked = 0L }
    private val gaps = TreeMap<Int, Gap>()
    /** The next one for the decoder; -1: waits for a whole one. */
    private var next = -1
    private var newest = -1
    private var lost = 0; private var asks = 0; private var wholes = 0; private var came = 0; private var bytes = 0L
    /** Asked for again although only late. */
    private var twice = 0

    private fun part(b: ByteBuffer, at: Long) {
        val n = b.int; val p = b.short.toInt() and 0xffff; val parts = b.short.toInt() and 0xffff; val whole = b.get().toInt() == 1; val made = b.long; val packed = b.long
        if (parts == 0 || p >= parts) return
        synchronized(pictures) {
            came++; bytes += b.remaining()
            if (next in (n + 1)..Int.MAX_VALUE) { twice++; return }
            gaps.remove(n)
            val f = pictures.getOrPut(n) { Picture(arrayOfNulls(parts), whole, made, packed, at) }
            if (p >= f.parts.size) return
            if (f.parts[p] != null) { twice++; return }
            f.parts[p] = ByteArray(b.remaining()).also { b.get(it) }
            f.left--; f.last = at
            if (n > newest) newest = n
            deliver(at)
        }
    }

    private fun deliver(at: Long) {
        if (next < 0) { val k = pictures.entries.lastOrNull { it.value.whole && it.value.left == 0 } ?: return; next = k.key; pictures.headMap(next).clear(); gaps.clear() }
        while (true) {
            val f = pictures[next] ?: return
            if (f.left > 0) return
            pictures.remove(next); next++
            val all = ByteArray(f.parts.sumOf { it!!.size }); var o = 0
            for (x in f.parts) { System.arraycopy(x!!, 0, all, o, x.size); o += x.size }
            marks.put(f.made, Mark(f.made, f.packed, at))
            synchronized(waiting) { waiting.addLast(Triple(all, f.made, f.whole)) }
            hand.post(feed)
        }
    }

    /** Looks every few milliseconds for what is missing. */
    private fun ask() {
        var clockAt = 0L; var reportAt = Wire.now()
        while (open) {
            Thread.sleep(3)
            val now = Wire.now()
            if (now - clockAt > 250_000) { clockAt = now; synchronized(asked) { if (asked.size > 20) asked.clear(); asked += now }; send(Wire.packet(Wire.TIME, 9).putLong(now).array()) }
            if (codec == null) continue
            synchronized(pictures) {
                if (next < 0) { if (now - wholeAt > 150_000) askWhole(now) } else {
                    for (n in next..newest) if (n !in pictures) gaps.getOrPut(n) { Gap(now) }
                    for ((n, g) in gaps) if (now - g.began > 2_000 && now - g.asked > 9_000) { g.asked = now; again(n, (0 until 40).toList()) }
                    for ((n, f) in pictures) {
                        if (f.left == 0 || now - f.last <= (if (n < newest) 3_000 else 7_000) || now - f.asked <= 9_000) continue
                        f.asked = now
                        val gone = f.parts.indices.filter { f.parts[it] == null }
                        lost += gone.size; again(n, gone)
                    }
                    // Too late to be mended.
                    val since = pictures[next]?.began ?: gaps[next]?.began
                    if (since != null && now - since > 120_000) { pictures.clear(); gaps.clear(); next = -1; askWhole(now) }
                }
            }
            if (now - reportAt > 1_000_000) { report(now - reportAt); reportAt = now }
            if (now - heardAt > 6_000_000) close("The connection to your device broke off")
        }
    }
    private fun again(n: Int, parts: List<Int>) {
        asks += parts.size
        for (few in parts.chunked(100)) { val o = Wire.packet(Wire.AGAIN, 300).putInt(n).put(few.size.toByte()); for (x in few) o.putShort(x.toShort()); send(o.array(), o.position()) }
    }
    private var wholeAt = 0L
    private fun askWhole(now: Long) { wholeAt = now; wholes++; send(byteArrayOf(Wire.WHOLE.toByte())) }

    // ---- the decoder. All of it on its own thread

    private val waiting = ArrayDeque<Triple<ByteArray, Long, Boolean>>()
    private val inputs = ArrayDeque<Int>()
    private val feed = Runnable {
        val c = codec ?: return@Runnable
        while (inputs.isNotEmpty()) {
            val (data, time, whole) = synchronized(waiting) { waiting.removeFirstOrNull() } ?: break
            val i = inputs.removeFirst()
            runCatching { c.getInputBuffer(i)!!.apply { clear(); put(data) }; c.queueInputBuffer(i, 0, data.size, time, if (whole) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0) }
        }
    }

    /** Null before the old one is gone. */
    fun surface(s: Surface?) { if (!open) return; val done = java.util.concurrent.CountDownLatch(1); hand.post { surface = s; if (s == null) end() else begin(); done.countDown() }; if (s == null) done.await(800, java.util.concurrent.TimeUnit.MILLISECONDS) }

    private fun end() { val c = codec ?: return; codec = null; held.clear(); android.view.Choreographer.getInstance().removeFrameCallback(drawn); inputs.clear(); synchronized(waiting) { waiting.clear() }; synchronized(pictures) { pictures.clear(); next = -1 }; runCatching { c.stop() }; runCatching { c.release() } }

    private fun begin() {
        val f = format ?: return; val s = surface ?: return
        if (codec != null || !open) return
        val mime = f.getString(MediaFormat.KEY_MIME)!!
        val name = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { !it.isEncoder && mime in it.supportedTypes && (Build.VERSION.SDK_INT < 29 || it.isHardwareAccelerated && !it.isAlias) && !it.name.contains("secure") }?.name
        if (name == null) { close("This TV cannot show the video"); return }
        // Each picture at once and not only when the next has come; a decoder that does not know these goes without.
        val quick = MediaFormat(f).apply {
            if (Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setInteger("vendor.low-latency.enable", 1)
            setInteger("vendor.qti-ext-dec-low-latency.enable", 1)
            setInteger("vendor.qti-ext-dec-picture-order.enable", 1)
        }
        var c = MediaCodec.createByCodecName(name)
        fun set(c: MediaCodec, f: MediaFormat) { c.setCallback(Show(), hand); c.configure(f, s, null, 0) }
        try { set(c, quick) } catch (e: Exception) { android.util.Log.w("beam", "not the quick way: $e"); c.release(); c = MediaCodec.createByCodecName(name); set(c, f) }
        c.setOnFrameRenderedListener({ _, time, at -> shown(time, at / 1000) }, hand)
        c.start(); codec = c; held.clear(); free = true
        android.view.Choreographer.getInstance().postFrameCallback(drawn)
        android.util.Log.i("beam", "shows with $name")
        send(byteArrayOf(Wire.READY.toByte()))
        synchronized(pictures) { next = -1; askWhole(Wire.now()) }
    }

    private inner class Show : MediaCodec.Callback() {
        override fun onInputBufferAvailable(c: MediaCodec, i: Int) { if (c === codec) { inputs.addLast(i); feed.run() } }
        override fun onOutputBufferAvailable(c: MediaCodec, i: Int, info: MediaCodec.BufferInfo) {
            marks.get(info.presentationTimeUs)?.decoded = Wire.now()
            if (free && held.isEmpty()) { free = false; give(c, i) } else { held.addLast(i); if (held.size > 3) drop(c) }
            if (!first) { first = true; told.shows() }
        }
        override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { android.util.Log.w("beam", e); if (c === codec) { end(); begin() } }
        override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) {}
    }
    private var first = false

    /**
     * At most one picture for each time the display is drawn: the display takes them one after the other and throws
     * none away, so whatever has queued up there once would stay for good. Of two that come together the second waits
     * for the next time, which looks smoother than leaving one out. Only when one always waits, it is left out.
     */
    private var free = true
    private val held = ArrayDeque<Int>()
    private var waits = 0
    private val drawn = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            val c = codec ?: return
            android.view.Choreographer.getInstance().postFrameCallback(this)
            if (held.isEmpty()) { free = true; waits = 0; return }
            give(c, held.removeFirst())
            waits = if (held.isEmpty()) 0 else waits + 1
            if (waits > 12) { waits = 0; drop(c) }
        }
    }
    private fun drop(c: MediaCodec) { runCatching { c.releaseOutputBuffer(held.removeFirst(), false) } }
    private fun give(c: MediaCodec, i: Int) { runCatching { c.releaseOutputBuffer(i, true) } }

    // ---- how long it took

    private class Mark(val made: Long, val packed: Long, val came: Long) { @Volatile var decoded = 0L; var shown = 0L }
    private val marks = object : LinkedHashMap<Long, Mark>() { override fun removeEldestEntry(e: MutableMap.MutableEntry<Long, Mark>) = size > 120 }.let { java.util.Collections.synchronizedMap(it) }
    private val done = ArrayList<Mark>()
    private fun shown(time: Long, at: Long) { val m = marks.remove(time) ?: return; m.shown = at; synchronized(done) { done += m } }

    private fun report(span: Long) {
        val all = synchronized(done) { done.toList().also { done.clear() } }.filter { it.decoded > 0 }
        val (l, a, w, parts, size) = synchronized(pictures) { listOf((lost - twice).coerceAtLeast(0).toLong(), asks.toLong(), wholes.toLong(), came.toLong(), bytes).also { lost = 0; twice = 0; asks = 0; wholes = 0; came = 0; bytes = 0 } }
        fun mean(f: (Mark) -> Long) = if (all.isEmpty()) 0f else all.map(f).average().toFloat() / 1000
        val t = Times(all.size * 1e6f / span, mean { it.packed - it.made }, mean { it.came - (it.packed - ahead) }, mean { it.decoded - it.came }, mean { it.shown - it.decoded }, (all.maxOfOrNull { it.shown - (it.made - ahead) } ?: 0) / 1000f, trip / 1000f, l.toInt(), a.toInt(), w.toInt(), size * 8f / span)
        told.times(t)
        val b = Wire.packet(Wire.REPORT, 300).putShort(l.coerceAtMost(0xffff).toShort()).putInt(parts.toInt()).text(t.toString().take(200)); send(b.array(), b.position())
    }

    // ---- controllers

    private var count = 0
    override fun open(n: Int) {}
    override fun close(n: Int, opened: Boolean) {}
    override fun tell(n: Int, buttons: Int, lx: Float, ly: Float, rx: Float, ry: Float, l2: Float, r2: Float, directions: Int) {
        val b = Wire.packet(Wire.PAD, 27).put(n.toByte()).putInt(count++).putInt(buttons).put(directions.toByte())
        for (v in floatArrayOf(lx, ly, rx, ry, l2, r2)) b.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        runCatching { outbox.execute { send(b.array(), b.position()) } }
    }
    /** Android lets nobody send on the main thread, where the controllers are heard. */
    private val outbox = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** Who is at the controllers here. */
    fun seats(all: List<Seat>) { val j = Seat.write(all); runCatching { outbox.execute { send(byteArrayOf(Wire.SEATS.toByte()) + j) } } }
    /** The menu of the game, which is at the device. */
    fun menu() { runCatching { outbox.execute { send(byteArrayOf(Wire.MENU.toByte())) } } }
    fun assign(key: String, player: Int) { runCatching { outbox.execute { val b = Wire.packet(Wire.ASSIGN, 230).text(key).put(player.toByte()); send(b.array(), b.position()) } } }

    fun close(why: String? = null) {
        synchronized(this) { if (!open) return; open = false }
        runCatching { outbox.execute { repeat(3) { runCatching { post(byteArrayOf(Wire.BYE.toByte()), 1) } } } }
        hand.post { end(); worker.quitSafely() }
        sound.close(); outbox.shutdown()
        runCatching { wifi?.release() }
        told.over(why)
    }
}

/** What a device says about the game it sends. */
class Hello(val width: Int, val height: Int, val fps: Int, val name: String, val id: String, val game: String, val mime: String, val head: ByteArray) {
    fun write(): ByteArray { val b = Wire.packet(Wire.HELLO, 1400).putInt(Wire.VERSION).putShort(width.toShort()).putShort(height.toShort()).put(fps.toByte()).text(name).text(id).text(game).text(mime).putShort(head.size.toShort()).put(head); return b.array().copyOf(b.position()) }
    companion object {
        /** After the kind; null: of another version. */
        fun read(b: ByteBuffer): Hello? { if (b.int != Wire.VERSION) return null; val w = b.short.toInt(); val h = b.short.toInt(); val f = b.get().toInt(); return Hello(w, h, f, b.text(), b.text(), b.text(), b.text(), ByteArray(b.short.toInt()).also { b.get(it) }) }
    }
}

/** The sound. A little of it waits, so that a late packet is not heard; what is too late is left out. */
private class Loud {
    private val waiting = ArrayDeque<ShortArray>()
    private val lock = Object()
    @Volatile private var open = true
    private var on = false
    private var last = -1

    fun take(b: ByteBuffer) {
        val n = b.int; val s = ShortArray(b.remaining() / 2) { b.short }
        synchronized(lock) {
            if (last in n..(n + 1000)) return
            last = n; waiting.addLast(s)
            // More than 90 ms: the two clocks do not run alike, or there was a pause.
            if (waiting.sumOf { it.size } > 48 * 2 * 90) while (waiting.sumOf { it.size } > 48 * 2 * 30) waiting.removeFirst()
            lock.notifyAll()
        }
        if (!on) { on = true; thread(name = "beam-sound", priority = Thread.MAX_PRIORITY) { play() } }
    }

    private fun play() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val f = android.media.AudioFormat.Builder().setSampleRate(48_000).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_STEREO).build()
        val least = android.media.AudioTrack.getMinBufferSize(48_000, android.media.AudioFormat.CHANNEL_OUT_STEREO, android.media.AudioFormat.ENCODING_PCM_16BIT)
        val t = android.media.AudioTrack.Builder().setAudioFormat(f).setBufferSizeInBytes(least).setPerformanceMode(android.media.AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_GAME).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build()).build()
        t.play()
        try {
            while (open) {
                val s = synchronized(lock) { if (waiting.isEmpty()) lock.wait(200); waiting.removeFirstOrNull() } ?: continue
                t.write(s, 0, s.size)
            }
        } finally { runCatching { t.stop() }; t.release() }
    }
    fun close() { open = false; synchronized(lock) { lock.notifyAll() } }
}
