package com.directgames.beam

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Surface
import com.directgames.beam.Wire.text
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import kotlin.concurrent.thread

/**
 * Shows this device's game on a television in the same network. To Android it is one more display ([display]),
 * whatever is put there is filmed by the video chip and sent at once. Controllers at the television come back
 * through [told].
 */
class Sender(private val context: Context, private val to: InetSocketAddress, private val width: Int, private val height: Int, private val fps: Int, private val told: Told, private val game: String = "", private val id: String = "", /** Bits a second at most; 0 = as much as goes well. */ private val most: Int = 0, private val kinds: List<String> = listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)) {
    interface Told {
        /** The television takes the picture. */
        fun ready()
        /** [n]: which of the television's controllers; buttons and directions as in play/Pads.kt. */
        fun pad(n: Int, buttons: Int, axes: FloatArray, directions: Int)
        fun times(t: String)
        /** Somebody at the television has to allow it first. */
        fun asks() {}
        /** The controllers at the television. */
        fun seats(all: List<Seat>) {}
        fun assign(key: String, player: Int) {}
        fun over(why: String?)
    }

    companion object {
        const val NAME = "DirectGames-TV"
        private const val KEPT = 256
        private const val MOST = 30_000_000
        private const val LEAST = 4_000_000
    }

    /** Made in [start]: Android lets nobody near the network on the main thread, where this object comes to life. */
    private var socket: DatagramSocket? = null
    private val worker = HandlerThread("beam-encode", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val hand = Handler(worker.looper)
    private val wifi = lock(context)
    private var codec: MediaCodec? = null
    private var screen: VirtualDisplay? = null
    private var surface: Surface? = null
    val display get() = screen?.display

    @Volatile private var open = true
    @Volatile private var ready = false
    @Volatile private var asking = false
    private var asked = false
    private var mime = MediaFormat.MIMETYPE_VIDEO_HEVC
    private var head = ByteArray(0)
    /** The last pictures in parts, for what gets lost. */
    private val sent = arrayOfNulls<Array<ByteArray>>(KEPT)
    private var number = 0
    private var rate = if (most > 0) most else minOf(MOST, width * height * 14)
    private var heardAt = System.currentTimeMillis()

    /** Not on the main thread. */
    fun start() {
        socket = DatagramSocket().apply { connect(to); runCatching { sendBufferSize = 2 shl 20; trafficClass = 0xa0 } }
        if (!open) { socket?.close(); return }
        val type = kinds.firstNotNullOfOrNull { m ->
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { it.isEncoder && m in it.supportedTypes && (Build.VERSION.SDK_INT < 29 || it.isHardwareAccelerated) && it.getCapabilitiesForType(m).videoCapabilities.isSizeSupported(width, height) }?.let { m to it }
        } ?: throw java.io.IOException("This device cannot make a video")
        mime = type.first
        fun format(quick: Boolean) = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_BIT_RATE, rate)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            // A whole picture only when one is asked for: it is many times as large as the others.
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 3600)
            // A picture that stands still is sent again, so that the last one never stays damaged.
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
            if (quick) {
                setInteger(MediaFormat.KEY_PRIORITY, 0)
                setInteger(MediaFormat.KEY_LATENCY, 1)
                setInteger(MediaFormat.KEY_OPERATING_RATE, fps * 4)
                if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                setInteger("vendor.qti-ext-enc-low-latency.enable", 1)
            }
        }
        var c = MediaCodec.createByCodecName(type.second.name)
        c.setCallback(Film(), hand)
        try { c.configure(format(true), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) } catch (e: Exception) {
            android.util.Log.w("beam", "not the quick way: $e"); c.release()
            c = MediaCodec.createByCodecName(type.second.name); c.setCallback(Film(), hand); c.configure(format(false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        codec = c
        val s = c.createInputSurface(); surface = s
        c.start()
        android.util.Log.i("beam", "sends with ${type.second.name}, ${width}x$height at $fps to $to")
        wifi?.acquire()
        thread(name = "beam-hears", priority = Thread.MAX_PRIORITY) { hear() }
        screen = context.getSystemService(DisplayManager::class.java).createVirtualDisplay(NAME, width, height, 320, s, DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        thread(name = "beam-hello") { hello() }
    }

    private fun send(b: ByteArray, n: Int = b.size) { runCatching { socket?.send(DatagramPacket(b, n)) } }

    private fun hello() {
        var end = System.currentTimeMillis() + 8_000
        while (open && !ready) {
            val h = synchronized(this) { head }
            if (h.isNotEmpty()) {
                val b = Wire.packet(Wire.HELLO, 1400).putInt(Wire.VERSION).putShort(width.toShort()).putShort(height.toShort()).put(fps.toByte()).text(Build.MODEL).text(id).text(game).text(mime).putShort(h.size.toShort()).put(h)
                send(b.array(), b.position())
            }
            if (asking) { asking = false; end = System.currentTimeMillis() + 60_000 }
            if (System.currentTimeMillis() > end) { close("The TV does not answer"); return }
            Thread.sleep(200)
        }
        // A television that is gone says nothing any more.
        while (open) { Thread.sleep(1000); if (System.currentTimeMillis() - heardAt > 6000) close("The connection to the TV broke off") }
    }

    private fun whole() { runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) } }

    private inner class Film : MediaCodec.Callback() {
        override fun onInputBufferAvailable(c: MediaCodec, i: Int) {}
        override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { android.util.Log.w("beam", e); close("The video could not be made") }
        override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) {
            val all = listOf("csd-0", "csd-1").mapNotNull { k -> f.getByteBuffer(k)?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } } }
            synchronized(this@Sender) { head = all.fold(ByteArray(0)) { a, b -> a + b } }
        }
        override fun onOutputBufferAvailable(c: MediaCodec, i: Int, info: MediaCodec.BufferInfo) {
            try {
                if (ready && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) c.getOutputBuffer(i)?.let { b -> b.position(info.offset).limit(info.offset + info.size); film(b, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) }
                c.releaseOutputBuffer(i, false)
            } catch (e: IllegalStateException) { /* closed meanwhile */ }
        }
    }

    private fun film(b: ByteBuffer, made: Long, key: Boolean) {
        val packed = Wire.now()
        heal(packed - made, packed)
        val parts = (b.remaining() + Wire.PART - 1) / Wire.PART
        if (parts > 0xffff) return
        val n = number++
        val all = Array(parts) { p ->
            val size = minOf(Wire.PART, b.remaining())
            val a = ByteArray(Wire.VIDEO_HEAD + size)
            ByteBuffer.wrap(a).put(Wire.VIDEO.toByte()).putInt(n).putShort(p.toShort()).putShort(parts.toShort()).put(if (key) 1 else 0).putLong(made).putLong(packed)
            b.get(a, Wire.VIDEO_HEAD, size)
            a
        }
        synchronized(sent) { sent[n % KEPT] = all }
        for (a in all) send(a)
    }

    /**
     * While a game needs the whole device the video chip falls behind, and as pictures come as fast as it works it
     * never catches up: everything would stay late for good. So it gets none for a moment, until its queue is empty.
     */
    private var late = 0
    private var resting = false
    private var restedAt = 0L
    private fun heal(age: Long, now: Long) {
        if (resting) { if (age < 45_000 || now - restedAt > 400_000) { resting = false; suspend(false) }; return }
        late = if (age > 60_000) late + 1 else 0
        if (late >= 8 && now - restedAt > 1_500_000) { late = 0; resting = true; restedAt = now; suspend(true); hand.postDelayed({ if (resting) { resting = false; suspend(false) } }, 400) }
    }
    private fun suspend(on: Boolean) { runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_SUSPEND, if (on) 1 else 0) }) } }

    fun players(all: List<Seat>) { val j = Seat.write(all); hand.post { send(byteArrayOf(Wire.PLAYERS.toByte()) + j) } }

    private fun hear() {
        val a = ByteArray(1500); val p = DatagramPacket(a, a.size); val socket = socket ?: return
        while (open) {
            p.length = a.size
            try { socket.receive(p) } catch (e: java.net.PortUnreachableException) { Thread.sleep(20); continue } catch (e: Exception) { if (open) Thread.sleep(5); continue }
            heardAt = System.currentTimeMillis()
            runCatching { heard(ByteBuffer.wrap(a, 0, p.length)) }
        }
    }

    private fun heard(b: ByteBuffer) {
        when (b.get().toInt()) {
            Wire.READY -> if (!ready) { ready = true; whole(); told.ready() }
            Wire.AGAIN -> {
                val n = b.int; val count = b.get().toInt() and 0xff
                val all = synchronized(sent) { sent[n % KEPT] } ?: return
                // Overwritten by a later one already.
                if (ByteBuffer.wrap(all[0], 1, 4).int != n) return
                repeat(count) { all.getOrNull(b.short.toInt() and 0xffff)?.let { send(it) } }
            }
            Wire.ASKS -> if (!asked) { asked = true; asking = true; told.asks() }
            Wire.SEATS -> told.seats(Seat.read(b))
            Wire.ASSIGN -> told.assign(b.text(), b.get().toInt())
            Wire.WHOLE -> whole()
            Wire.TIME -> { val t = b.long; val o = Wire.packet(Wire.TIME_IS, 17).putLong(t).putLong(Wire.now()); send(o.array()) }
            Wire.PAD -> { val n = b.get().toInt(); b.int; val buttons = b.int; val directions = b.get().toInt(); val axes = FloatArray(6) { b.short / 32767f }; told.pad(n, buttons, axes, directions) }
            Wire.REPORT -> { val lost = b.short.toInt() and 0xffff; val parts = b.int; val s = b.text(); adapt(lost, parts); told.times("$s, set to ${rate / 1_000_000} Mbit/s") }
            Wire.BYE -> close(null)
        }
    }

    /** Less when the network loses much, slowly more when it does not. */
    private var good = 0
    private fun adapt(lost: Int, parts: Int) {
        // Up in few steps: each change costs the video chip a moment.
        good = if (lost * 500 < parts) good + 1 else 0
        val now = when { lost > 8 && lost * 50 > parts -> (rate * 0.75).toInt(); good >= 6 -> { good = 0; rate + 5_000_000 }; else -> rate }.coerceIn(LEAST, if (most > 0) most else MOST)
        if (now == rate) return
        rate = now
        runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, now) }) }
    }

    private var sounds = 0
    /** Stereo at 48000, 5 ms at most. */
    fun sound(s: ShortArray, n: Int) { if (!ready) return; val b = Wire.packet(Wire.SOUND, 5 + n * 2).putInt(sounds++); for (i in 0 until n) b.putShort(s[i]); send(b.array()) }
    fun numbers(on: Boolean) { repeat(2) { send(byteArrayOf(Wire.NUMBERS.toByte(), if (on) 1 else 0)) } }

    fun rumble(n: Int, strong: Int, weak: Int, ms: Int) { if (ready) { val b = Wire.packet(Wire.RUMBLE, 8).put(n.toByte()).putShort(strong.toShort()).putShort(weak.toShort()).putShort(ms.coerceAtMost(30_000).toShort()); hand.post { send(b.array()) } } }

    fun close(why: String? = null) {
        synchronized(this) { if (!open) return; open = false }
        repeat(3) { send(byteArrayOf(Wire.BYE.toByte())) }
        runCatching { screen?.release() }
        hand.post { runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { surface?.release() }; worker.quitSafely() }
        runCatching { socket?.close() }
        runCatching { wifi?.release() }
        told.over(why)
    }
}

/** Without it a Wi-Fi chip sleeps between packets, which costs more than all the rest. */
internal fun lock(c: Context): WifiManager.WifiLock? = runCatching {
    @Suppress("DEPRECATION")
    c.applicationContext.getSystemService(WifiManager::class.java).createWifiLock(if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF, "DirectGames").apply { setReferenceCounted(false) }
}.getOrNull()
