package com.directgames.beam

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Surface
import java.nio.ByteBuffer
import kotlin.concurrent.thread

/** A game of this television's own, for others who watch. It works only while somebody does. */
abstract class Source(protected val game: String) {
    protected val cutter = Cutter()
    /** What watchers are told first; null: nothing to see yet. */
    @Volatile var hello: ByteArray? = null; protected set
    private var number = 0
    @Volatile protected var open = false

    fun start() { if (open) return; open = true; begin() }
    fun stop() { if (!open) return; open = false; hello = null; end() }
    protected abstract fun begin()
    protected abstract fun end()
    /** A whole picture is wanted. */
    abstract fun whole()
    fun again(b: ByteBuffer) = cutter.again(b)
    protected fun film(b: ByteBuffer, made: Long, key: Boolean) { if (open) cutter.cut(b, made, Wire.now(), key)?.forEach { Hub.cast(it) } }
    /** Stereo at 48000. */
    protected fun sound(s: ShortArray, from: Int, n: Int) { var i = from; while (i < from + n) { val k = minOf(480, from + n - i); val b = Wire.packet(Wire.SOUND, 5 + k * 2).putInt(number++); for (x in i until i + k) b.putShort(s[x]); Hub.cast(b.array()); i += k } }
}

/** Films what is drawn into [surface] with the box's own video chip. */
class Film(game: String, private val width: Int, private val height: Int, private val surface: (Surface?) -> Unit, private val hear: (ShortArray) -> Int) : Source(game) {
    private var codec: MediaCodec? = null
    private var input: Surface? = null
    private var worker: HandlerThread? = null

    override fun begin() {
        val t = HandlerThread("film", Process.THREAD_PRIORITY_DISPLAY).apply { start() }; worker = t
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val f = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000); setInteger(MediaFormat.KEY_FRAME_RATE, 60); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 10)
            setInteger(MediaFormat.KEY_PRIORITY, 0); setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
        }
        try {
            val c = MediaCodec.createEncoderByType(mime); codec = c
            c.setCallback(object : MediaCodec.Callback() {
                private var head = ByteArray(0)
                override fun onInputBufferAvailable(c: MediaCodec, i: Int) {}
                override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { android.util.Log.w("beam", "film", e) }
                private fun greet() { hello = Hello(width, height, 60, android.os.Build.MODEL, "", game, mime, head).write() }
                override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) { val all = listOf("csd-0", "csd-1").mapNotNull { k -> f.getByteBuffer(k)?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } } }; if (all.isNotEmpty()) { head = all.fold(ByteArray(0)) { a, b -> a + b }; greet() } }
                override fun onOutputBufferAvailable(c: MediaCodec, i: Int, info: MediaCodec.BufferInfo) {
                    try {
                        c.getOutputBuffer(i)?.takeIf { info.size > 0 }?.let { b ->
                            b.position(info.offset).limit(info.offset + info.size)
                            // Some chips hand the head out as a picture of its own.
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) { head = ByteArray(b.remaining()).also { b.get(it) }; greet() }
                            else film(b, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0)
                        }
                        c.releaseOutputBuffer(i, false)
                    } catch (e: IllegalStateException) { /* closed meanwhile */ }
                }
            }, Handler(t.looper))
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val s = c.createInputSurface(); input = s
            c.start(); surface(s)
            android.util.Log.i("beam", "films for others with ${c.name}, ${width}x$height")
        } catch (e: Exception) { android.util.Log.w("beam", "no film", e); stop(); return }
        thread(name = "film-sound", isDaemon = true) { val s = ShortArray(480); while (open) { val n = hear(s); if (n > 0) sound(s, 0, n) else Thread.sleep(3) } }
    }
    override fun end() { runCatching { surface(null) }; val c = codec; codec = null; val w = worker; worker = null; w?.let { Handler(it.looper).post { runCatching { c?.stop() }; runCatching { c?.release() }; input?.release(); input = null; it.quitSafely() } } }
    override fun whole() { runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) } }
}

/** Passes on a video that comes here made already: a streamed game. [ask]: a whole picture from where it comes. */
class Passed(game: String, private val ask: () -> Unit) : Source(game) {
    private var size = 0 to 0
    private var kind = ""
    override fun begin() { greet(); ask() }
    override fun end() {}
    override fun whole() = ask()
    private fun greet() { if (size.first > 0 && kind.isNotEmpty()) hello = Hello(size.first, size.second, 60, android.os.Build.MODEL, "", game, kind, ByteArray(0)).write() }
    fun comes(mime: String, width: Int, height: Int) { if (kind == mime && size == width to height) return; kind = mime; size = width to height; if (open) greet() }
    val wanted get() = open
    fun picture(b: ByteBuffer, key: Boolean) = film(b, Wire.now(), key)
    fun heard(data: ByteArray, rate: Int, channels: Int) {
        if (!open || rate != 48_000) return
        val b = ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val s = if (channels == 2) ShortArray(b.remaining()).also { b.get(it) } else ShortArray(b.remaining() * 2).also { o -> for (i in 0 until b.remaining()) { val v = b.get(i); o[i * 2] = v; o[i * 2 + 1] = v } }
        sound(s, 0, s.size)
    }
}
