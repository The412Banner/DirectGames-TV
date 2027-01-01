package com.directgames.retro

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.view.KeyEvent
import android.view.Surface
import com.directgames.core.Settings
import com.directgames.play.GameScreen
import com.directgames.play.Pads
import com.directgames.ui.Line
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** A game for an old console, in a process of its own that ends with it: engines are not made to be started twice. */
class RetroActivity : GameScreen() {
    companion object {
        fun open(c: Context, g: RetroGame) = c.startActivity(Intent(c, RetroActivity::class.java).putExtra("game", g.id))
        private const val SLOTS = 5
        private const val AUTO = "auto"
        private val LOOKS = listOf("Sharp", "Smooth", "Plain pixels", "Tube TV", "Handheld screen", "TV cable")
        private val SHAPES = listOf("The console's", "Whole screen", "4:3", "16:9")
        private val SPEEDS = listOf(1f, 1.5f, 2f, 3f, 4f)
    }

    private var game: RetroGame? = null
    private lateinit var core: Core
    override val title get() = game?.name.orEmpty()
    override val art get() = game?.cover?.takeIf { it.isFile }
    @Volatile private var surface: Surface? = null
    @Volatile private var alive = false
    @Volatile private var over = false
    private val stats = FloatArray(16)
    private var speed = 1f
    private var own = 0f

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        RetroGames.open(this)
        val g = RetroGames.games.firstOrNull { it.id == intent.getStringExtra("game") }
        if (g == null || state != null) { finish(); return }
        game = g; core = RetroGames.core(g)
        pads = Pads(RetroPad(g)) { open() }.apply { connect() }
        ui.post(tick)
        thread(name = "retro") { play(g) }
    }

    private fun say(what: String) = ui.post { if (step != null) { step = what; progress = 0f } }

    private fun play(g: RetroGame) {
        val why: String? = try {
            if (!RetroEngines.here(core)) { say("Getting ${core.title}"); RetroEngines.get(core) { f -> ui.post { progress = f } } }
            RetroGames.missing(g.system).takeIf { it.isNotEmpty() }?.let { m -> throw IOException("${g.system.title} needs a BIOS file: " + m.joinToString { b -> b.name.substringAfterLast('/').let { if (it == "*") "PS2 BIOS" else it } }) }
            say("")
            val file = RetroEngines.prepare(g)
            if (leaving) null else {
                RetroGames.played(g.id)
                Retro.load()
                Retro.log(File(filesDir, "engine.log").apply { writeText("") }.path)
                val set = RetroGames.settings(g, core)
                alive = true
                thread { waitRunning(); surface?.let { Retro.surface(it) }; about() }
                Retro.run(RetroEngines.file(core).path, file.path, RetroGames.system.path, RetroGames.saves(g.console).path, g.plain, set.entries.joinToString("\n") { "${it.key}\t${it.value}" }, "", core.draws, Retro.language(java.util.Locale.getDefault().language), 64, RetroGames.device(g.system, core.id, g.id, 0))
            }
        } catch (t: Throwable) {
            android.util.Log.e("DirectGames-TV", "retro", t)
            (t as? IOException)?.message ?: "The game did not start"
        }
        alive = false; over = true
        ui.post { if (why != null && !leaving) { close(); step = null; problem = why } else end() }
    }

    private fun waitRunning() { val end = System.currentTimeMillis() + 30_000; val s = FloatArray(16); while (!over && System.currentTimeMillis() < end) { Retro.stats(s); if (s[0] != 0f) return; Thread.sleep(20) } }

    /** What the engine says about its settings is kept: the next time it is known before it runs. */
    private fun about() {
        if (over) return
        Retro.about().let { if (it.length > 10) RetroGames.about(core, it) }
        ui.post { look(value("look")?.toIntOrNull() ?: 0); if (step != null) step = null }
    }

    /** A PlayStation's engine asks for a BIOS at every start, though it has one of its own and games run with that. */
    private fun matters(said: String) = !(core.id == "pcsx_rearmed" && "BIOS file found" in said)

    private val tick = object : Runnable {
        private var round = 0
        override fun run() {
            if (alive) {
                Retro.stats(stats)
                if (stats[6] > 0.1f && stats[6] != own) { own = stats[6]; fit() }
                if (round++ % 10 == 0) { numbers = "${stats[1].roundToInt()} FPS · ${stats[4].toInt()} × ${stats[5].toInt()}"; Retro.message()?.takeIf(::matters)?.let(::tell) }
                for (n in 0 until Pads.PLACES) rumble(n, Retro.rumble(n))
            }
            ui.postDelayed(this, 100)
        }
    }
    private val rumbling = IntArray(Pads.PLACES)
    private fun rumble(n: Int, now: Int) { if (now == 0 && rumbling[n] == 0) return; rumbling[n] = now; pads?.vibrate(n, now ushr 16, now and 0xffff, 250) }

    override fun surface(s: Surface?) { surface = s; if (alive) Retro.surface(s) }
    override fun paused(on: Boolean) { if (alive) Retro.order(if (on) Retro.PAUSE else Retro.RESUME, 0f, "") }

    // ---- the menu. A choice is for all games of the console.

    override val source by lazy {
        val a = own.takeIf { it in 0.3f..3f } ?: (4f / 3)
        com.directgames.beam.Film(title, ((720 * a) / 16).roundToInt() * 16, 720, { s -> Retro.tap(s != null); Retro.other(s); Retro.order(Retro.MIRROR, if (s != null) 1f else 0f, "") }, { o -> if (alive) Retro.heard(o) else 0 })
    }

    private fun value(name: String) = game?.let { RetroGames.value(it.id, name) ?: RetroGames.value(it.console, name) }
    private fun value(name: String, v: String) { game?.let { RetroGames.value(it.console, name, v) } }

    override val shape get() = when (value("shape")?.toIntOrNull() ?: 0) { 1 -> 0f; 2 -> 4f / 3; 3 -> 16f / 9; else -> own.takeIf { it > 0.1f } ?: (4f / 3) }
    private fun look(n: Int) { if (alive) Retro.order(Retro.LOOK, n.toFloat(), "") }

    private fun state(slot: String) = game!!.let { File(RetroGames.states(it.console), "${it.plain}.$slot") }
    private fun date(f: File) = if (f.isFile) java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(f.lastModified())) else "Empty"
    private fun order(what: Int, text: String, good: String, bad: String) { thread { val ok = Retro.done(what, 0f, text, 15_000); ui.post { tell(if (ok) good else bad) } } }

    override fun lines(): List<Line> {
        val about = runCatching { JSONObject(Retro.about()) }.getOrDefault(JSONObject())
        val discs = about.optInt("discs")
        val g = game ?: return emptyList()
        return listOfNotNull(
            Line("Resume") { close() },
            Line("Save", page = { (1..SLOTS).map { n -> Line("Slot $n", now = date(state("$n"))) { order(Retro.SAVE, state("$n").path, "Saved in slot $n", "This could not be saved"); close() } } }).takeIf { about.optBoolean("states") },
            Line("Load", page = { (listOf(AUTO) + (1..SLOTS).map { "$it" }).filter { state(it).isFile }.map { n -> Line(if (n == AUTO) "Where you stopped" else "Slot $n", now = date(state(n))) { order(Retro.LOAD, state(n).path, "Loaded", "This could not be loaded"); close() } }.ifEmpty { listOf(Line("Nothing is saved yet") {}) } }).takeIf { about.optBoolean("states") },
            Line("Speed", now = "${speed.toString().removeSuffix(".0")}×", choices = SPEEDS.map { "$it" to "${it.toString().removeSuffix(".0")}×" }, chosen = "$speed") { v -> speed = v.toFloat(); Retro.order(Retro.SPEED, speed, "") },
            Line("Look", now = LOOKS.getOrNull(value("look")?.toIntOrNull() ?: 0), choices = LOOKS.mapIndexed { i, l -> "$i" to l }, chosen = value("look") ?: "0") { v -> value("look", v); look(v.toInt()) },
            Line("Shape", now = SHAPES.getOrNull(value("shape")?.toIntOrNull() ?: 0), choices = SHAPES.mapIndexed { i, l -> "$i" to l }, chosen = value("shape") ?: "0") { v -> value("shape", v); fit() },
            Line("Disc", now = "${about.optInt("disc") + 1} of $discs", choices = (0 until discs).map { "$it" to "Disc ${it + 1}" }, chosen = "${about.optInt("disc")}") { v -> thread { val ok = Retro.done(Retro.DISC, v.toFloat()); ui.post { tell(if (ok) "Disc ${v.toInt() + 1}" else "That did not work") } } }.takeIf { discs > 1 },
            keyboard()?.let { Line("Keyboard on the screen", now = it) { close() } },
            Line("Engine settings", page = { settings(g, about) }),
            Line("Engine", now = core.title, choices = g.system.cores.filter { it in RetroGames.offered }.map { it to Consoles.cores.getValue(it).title }, chosen = core.id) { v -> RetroGames.core(g.console, v); tell("From the next start") }.takeIf { g.system.cores.count { it in RetroGames.offered } > 1 },
            players(),
            Line("Numbers on the screen", now = if (Settings.numbers) "On" else "Off") { Settings.numbers(!Settings.numbers) },
            Line("Restart") { Retro.order(Retro.RESET, 0f, ""); close() },
            Line("End game", bad = true) { quit() },
        )
    }

    /** The button that brings up the engine's own keyboard, where it has one. */
    private fun keyboard(): String? = when (core.id) { "vice_x64", "vice_xvic", "vice_xplus4", "puae", "puae2021", "fuse" -> "Select"; "dosbox_pure" -> "Left stick, pressed"; "atari800" -> if (game?.console == "atari800") "Left stick, pressed" else null; "hatarib" -> "L1"; else -> null }

    private fun settings(g: RetroGame, about: JSONObject): List<Line> {
        val (all, _) = Setting.all(about)
        val now = RetroGames.settings(g, core)
        val main = core.main.mapNotNull { k -> all.firstOrNull { it.key == k } }
        fun line(s: Setting) = (now[s.key] ?: s.standard).let { v -> Line(s.name, now = s.label(v), choices = s.values.map { it.first to s.label(it.first) }, chosen = v) { n -> RetroGames.set(g.console, core, s.key, n); Retro.set(s.key, n) } }
        val rest = all.filter { it !in main }
        return main.map(::line) + listOfNotNull(Line("All settings", page = { rest.map(::line) }).takeIf { rest.isNotEmpty() }, Line("Back to the usual") { RetroGames.reset(g.console, core); tell("From the next start") })
    }

    /** A plugged-in keyboard types on a home computer. Its arrows stay directions, as the remote's are. */
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (playing && alive && game?.system?.computer == true && !Pads.isPad(e.device)) RetroKeys.of(e.keyCode)?.let { k -> if (e.repeatCount == 0) Retro.key(k, e.unicodeChar, e.action == KeyEvent.ACTION_DOWN); return true }
        return super.dispatchKeyEvent(e)
    }

    override fun quit() {
        if (leaving) return
        leaving = true; close(); step = "Ending the game…"
        pads?.close()
        if (!alive) { ui.postDelayed({ end() }, 200); return }
        thread {
            Retro.order(Retro.RESUME, 0f, "")
            runCatching { if (JSONObject(Retro.about()).optBoolean("states")) Retro.done(Retro.SAVE, 0f, state(AUTO).path) }
            Retro.stop()
            val until = System.currentTimeMillis() + 6000
            while (!over && System.currentTimeMillis() < until) Thread.sleep(30)
            if (!over) ui.post { end() }
        }
    }
    /** The process goes with everything the engine has opened. */
    private fun end() { finish(); ui.postDelayed({ Process.killProcess(Process.myPid()) }, 250) }

    /** The game waits behind its menu. What was reached is kept, as Android may need the memory. */
    override fun onStop() {
        super.onStop()
        if (isFinishing || leaving) return
        if (!alive) { quit(); return }
        open()
        thread { runCatching { if (JSONObject(Retro.about()).optBoolean("states")) Retro.done(Retro.SAVE, 0f, state(AUTO).path) } }
    }
}
