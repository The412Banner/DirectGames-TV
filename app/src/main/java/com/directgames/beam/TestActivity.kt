package com.directgames.beam

import android.app.Presentation
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.Choreographer
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import java.net.InetSocketAddress
import kotlin.concurrent.thread

/** To measure the delay: the same running clock here and on the television, to be filmed together. Started by hand: --es to 192.168.1.5:4000. */
class TestActivity : ComponentActivity() {
    private var sender: Sender? = null

    /** Milliseconds in large figures, and moving colour, so that the video has something to do. */
    private class Clock(c: Context) : View(c), Choreographer.FrameCallback {
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 260f; typeface = android.graphics.Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
        private val box = Paint()
        override fun onAttachedToWindow() { super.onAttachedToWindow(); Choreographer.getInstance().postFrameCallback(this) }
        override fun doFrame(t: Long) { if (isAttachedToWindow) { invalidate(); Choreographer.getInstance().postFrameCallback(this) } }
        override fun onDraw(g: Canvas) {
            val ms = System.nanoTime() / 1_000_000
            g.drawColor(Color.rgb(10, 14, 26))
            for (i in 0 until 40) { box.color = Color.HSVToColor(floatArrayOf((i * 9 + ms / 20) % 360f, 0.7f, 0.5f)); val x = ((ms / 3 + i * 97) % (width + 200)) - 200f; val y = (i * height / 40f); g.drawRect(x, y, x + 180, y + height / 50f, box) }
            g.drawText(String.format(java.util.Locale.US, "%05d", ms % 100_000), width / 2f, height / 2f + 90, ink)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val said = TextView(this).apply { setTextColor(Color.WHITE); textSize = 16f; setPadding(40, 40, 40, 40) }
        setContentView(FrameLayout(this).apply { addView(Clock(context)); addView(said) })
        val (host, port) = intent.getStringExtra("to").orEmpty().split(':').let { (it.getOrNull(0) ?: "") to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        if (port == 0) { said.text = "--es to host:port"; return }
        thread {
            val s = Sender(this, InetSocketAddress(host, port), intent.getIntExtra("w", 1920), intent.getIntExtra("h", 1080), 60, object : Sender.Told {
                override fun ready() { android.util.Log.i("beam", "the television is ready") }
                override fun pad(n: Int, buttons: Int, axes: FloatArray, directions: Int) { runOnUiThread { said.text = "pad $n: $buttons $directions ${axes.joinToString { "%.2f".format(it) }}" } }
                override fun times(t: String) { android.util.Log.i("beam", t) }
                override fun over(why: String?) { android.util.Log.i("beam", "over: $why"); runOnUiThread { finish() } }
            }, game = "Clock", id = "clock", kinds = if (intent.getBooleanExtra("avc", false)) listOf("video/avc") else listOf("video/hevc", "video/avc"))
            sender = s
            try { s.start() } catch (e: Exception) { android.util.Log.w("beam", e); runOnUiThread { said.text = e.toString() }; return@thread }
            runOnUiThread { s.display?.let { d -> Presentation(this, d).apply { setContentView(Clock(context)); show() } } }
        }
    }
    override fun onDestroy() { super.onDestroy(); thread { sender?.close() } }
}
