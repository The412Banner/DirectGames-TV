package com.directgames.play

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.directgames.beam.Hub
import com.directgames.beam.Receiver
import com.directgames.beam.Times
import com.directgames.core.Settings
import com.directgames.ui.Line
import kotlin.math.roundToInt

/** A game that runs on a phone or handheld in the same network. */
class BeamActivity : GameScreen() {
    companion object { fun open(c: Context) = c.startActivity(Intent(c, BeamActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    private var receiver: Receiver? = null
    override val title get() = Hub.hello?.let { h -> h.game.ifEmpty { h.name } }.orEmpty()
    override val shape get() = Hub.hello?.let { it.width.toFloat() / it.height } ?: (16f / 9)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val r = Hub.receiver
        if (r == null || state != null) { finish(); return }
        receiver = r
        step = "Connecting…"
        // The remote opens the menu of this app, a controller the one of the game, if that can be seen here.
        pads = Pads(r, each = true) { remote -> if (remote) open() else r.menu() }.apply { changed = ::tellSeats; connect() }
        ui.post(again)
    }

    /** The device decides who is which player; here is its list. */
    private var theirs by mutableStateOf<List<com.directgames.beam.Seat>>(emptyList())
    override val seats get() = theirs
    override fun assign(key: String, player: Int) { theirs = theirs.map { if (it.key == key) it.copy(player = player) else it }; receiver?.assign(key, player) }
    fun ownMenu() { open() }
    private fun tellSeats() { pads?.let { receiver?.seats(it.seats()) } }
    private val again = object : Runnable { override fun run() { tellSeats(); ui.postDelayed(this, 1000) } }

    // On any thread
    fun players(all: List<com.directgames.beam.Seat>) { ui.post { theirs = all } }
    fun shows() { ui.post { step = null } }
    fun times(t: Times) { ui.post { numbers = "${t.fps.roundToInt()} FPS · ${t.all.roundToInt()} ms · ${t.mbit.roundToInt()} Mbit/s" } }
    fun over(why: String?) { ui.post { if (!leaving) { if (why == null) end() else { close(); step = null; problem = why } } } }

    override fun surface(s: Surface?) { receiver?.surface(s) }

    override fun lines() = listOf(
        Line("Resume") { close() },
        Line("Game menu") { close(); receiver?.menu() },
        players(),
        Line("Numbers on the screen", now = if (Settings.numbers) "On" else "Off") { Settings.numbers(!Settings.numbers) },
        Line("Stop", bad = true) { quit() },
    )

    override fun quit() { if (leaving) return; pads?.close(); receiver?.close(); end() }
    private fun end() { leaving = true; finish() }
    override fun onStop() { super.onStop(); if (!isFinishing) quit() }
    override fun onDestroy() { if (!leaving) { leaving = true; receiver?.close() }; super.onDestroy() }
}
