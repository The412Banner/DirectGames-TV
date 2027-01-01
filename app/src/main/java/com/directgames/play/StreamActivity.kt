package com.directgames.play

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Surface
import com.directgames.core.Settings
import com.directgames.ui.Line
import com.directgames.xbox.Cloud
import com.directgames.xbox.XboxGame
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** A game that runs on one of Microsoft's consoles. */
class StreamActivity : GameScreen(), Stream.Told {
    companion object {
        fun open(c: Context, g: XboxGame) = c.startActivity(Intent(c, StreamActivity::class.java).putExtra("stream", g.stream).putExtra("name", g.name).putExtra("art", g.wide))
        private const val AWAY_MS = 60_000L
    }

    override val title get() = intent.getStringExtra("name").orEmpty()
    override val art get() = intent.getStringExtra("art")
    @Volatile private var stream: Stream? = null
    @Volatile private var surface: Surface? = null
    private var size = 0 to 0
    private var delay = 0
    private var muted = false
    override val source by lazy { com.directgames.beam.Passed(title) { stream?.wholePicture() } }
    private val alive = Executors.newSingleThreadScheduledExecutor()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) { finish(); return }
        alive.scheduleWithFixedDelay({ if (step == null && !leaving) runCatching { Cloud.alive() } }, 30, 30, TimeUnit.SECONDS)
        ui.post(tick)
        begin()
    }

    private fun begin() {
        problem = null; step = "Looking for a free console…"
        thread(name = "stream") {
            try {
                Cloud.start(intent.getStringExtra("stream")!!, { s -> ui.post { if (step != null) step = s } }) { !leaving }
                ui.post { if (step != null) step = "Connecting…" }
                val s = Stream(this, this, source)
                synchronized(this) { stream = s; s.screen(surface) }
                ui.post { pads = Pads(s, menu = ::open).apply { connect() } }
                s.connect(Cloud::ask)
            } catch (e: Exception) {
                android.util.Log.w("DirectGames-TV", "stream", e)
                if (!leaving) over((e as? IOException)?.message ?: "The connection could not be made")
            }
        }
    }

    private fun over(why: String) = ui.post { if (!leaving) { menuOff(); step = null; problem = why; thread { drop() } } }
    private fun menuOff() = close()
    private fun drop() { val s = synchronized(this) { stream.also { stream = null } }; runCatching { s?.close() }; Cloud.stop() }

    // ---- from the connection, on any thread

    override fun size(width: Int, height: Int) { size = width to height }
    override fun state(problem: String?, over: Boolean) { ui.post { when { leaving -> {}; over -> over(problem ?: "The connection to the console was lost"); problem != null -> tell(problem); else -> step = null } } }
    override fun rumble(n: Int, strong: Int, weak: Int, ms: Int) { pads?.vibrate(n, strong, weak, ms) }

    private val tick = object : Runnable {
        override fun run() {
            val s = stream
            if (s != null && step == null && (Settings.numbers || menu)) {
                s.delay { ms -> delay = ms }
                numbers = listOfNotNull("${s.times.fps().roundToInt()} FPS", "$delay ms".takeIf { delay > 0 }, "${size.first} × ${size.second}".takeIf { size.first > 0 }).joinToString(" · ")
            }
            ui.postDelayed(this, 1000)
        }
    }

    override fun surface(s: Surface?) { synchronized(this) { surface = s; stream?.screen(s) } }

    override fun lines() = listOf(
        Line("Resume") { close() },
        Line("Xbox button") { close(); ui.postDelayed({ stream?.guide() }, 150) },
        players(),
        Line("Sound", now = if (muted) "Off" else "On") { muted = !muted; stream?.mute(muted) },
        Line("Numbers on the screen", now = if (Settings.numbers) "On" else "Off") { Settings.numbers(!Settings.numbers) },
        Line("End game", bad = true) { quit() },
    )

    override fun quit() {
        if (leaving) return
        leaving = true; step = "Ending the game…"; close()
        pads?.close(); alive.shutdownNow()
        thread { drop(); ui.post { finish() } }
    }

    /** Nobody sees the game any more. It waits a little, in case that was a mistake; then the console is given back. */
    private val away = Runnable { quit() }
    override fun onStop() { super.onStop(); if (isFinishing || leaving) return; pads?.release(); stream?.mute(true); ui.postDelayed(away, AWAY_MS) }
    override fun onStart() { super.onStart(); ui.removeCallbacks(away); if (!muted) stream?.mute(false) }
    override fun onDestroy() { if (!leaving) { leaving = true; alive.shutdownNow(); thread { drop() } }; super.onDestroy() }
}
