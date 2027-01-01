package com.directgames.play

import android.os.CombinedVibration
import android.os.VibrationEffect
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.directgames.beam.Seat
import com.directgames.core.Settings
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Controllers, up to four, and the television's remote, which plays along as the first one. From DirectGames
 * (play/Pads.kt). [menu]: Select and Start were held together, or the controller's middle button was pressed.
 */
class Pads(private val way: Way, /** Each controller has a number of its own, and who is which player is decided elsewhere. */ private val each: Boolean = false, /** True: the television's remote asks, not a controller. */ private val menu: (Boolean) -> Unit) {
    /** Where the controllers' states go. Directions: 1 up, 2 right, 4 down, 8 left; a stick goes to the right and down. */
    interface Way {
        fun open(n: Int)
        fun tell(n: Int, buttons: Int, lx: Float, ly: Float, rx: Float, ry: Float, l2: Float, r2: Float, directions: Int)
        fun close(n: Int, opened: Boolean)
    }

    companion object {
        const val PLACES = 4
        private const val SEATS = 8
        private const val DEAD = 0.12f
        private const val SELECT = 1 shl 6
        private const val START = 1 shl 7
        private const val HELD_MS = 700L

        fun isPad(d: InputDevice?) = d != null && !d.isVirtual &&
            (d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD || d.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK) &&
            d.motionRanges.any { it.axis == MotionEvent.AXIS_X && abs(it.min) > 0 }

        /** In menus a controller's buttons do what the remote's do. */
        fun plain(e: KeyEvent): KeyEvent {
            val k = when (e.keyCode) { KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_DPAD_CENTER; KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BACK; else -> return e }
            return KeyEvent(e.downTime, e.eventTime, e.action, k, e.repeatCount, e.metaState, e.deviceId, e.scanCode, e.flags and KeyEvent.FLAG_FALLBACK.inv(), e.source)
        }
    }

    /** Somebody with a controller, or the remote. [number] stays the same while it is here. */
    private class State(val key: String, val name: String, val where: String, val number: Int, val device: Int?) {
        var player = 0
        var shake: ((Int, Int, Int) -> Unit)? = null
        var buttons = 0
        var keys = 0
        var hat = 0
        val axes = FloatArray(6)
        val triggers = Triggers()
        var vibrating = false
        var usedAt = 0L
        fun rest() { buttons = 0; keys = 0; hat = 0; axes.fill(0f); triggers.release() }
    }

    private val all = ArrayList<State>()
    private val remote = State(Seat.REMOTE, "Remote", "TV", SEATS - 1, null).also { it.player = Settings.player(Seat.REMOTE) ?: 0; all += it }
    private val opened = BooleanArray(SEATS)
    private val clock = android.os.Handler(android.os.Looper.getMainLooper())
    private val held = Runnable { release(); menu(false) }
    /** Somebody came or went, or plays as another one now. */
    var changed: () -> Unit = {}

    private fun open(n: Int) { if (n >= 0 && !opened[n]) { opened[n] = true; way.open(n) } }
    private fun out(s: State) = if (each) s.number else s.player

    private fun take(key: String, name: String, where: String, device: Int?): State? {
        val number = (0 until SEATS - 1).firstOrNull { n -> all.none { it.number == n } } ?: return null
        val s = State(key, name, where, number, device)
        // What was chosen for it once; else the first free player. The remote takes nobody's place.
        s.player = Settings.player(key) ?: (0 until PLACES).firstOrNull { n -> all.none { it !== remote && it.player == n } } ?: -1
        all += s; open(out(s)); publish(out(s)); changed()
        return s
    }
    private fun of(device: Int): State? = all.firstOrNull { it.device == device } ?: InputDevice.getDevice(device)?.let { d ->
        gone()
        // Two of the same kind are told apart by their own number.
        val key = d.descriptor ?: d.name
        // Android names a controller after one of its parts.
        take(if (all.any { it.key == key }) "$key#${d.id}" else key, d.name.removeSuffix(" Touchpad").removeSuffix(" Motion Sensors"), "TV", device)
    }
    private fun gone() { for (s in all.filter { it.device != null && InputDevice.getDevice(it.device) == null }) { all -= s; s.rest(); publish(out(s)) } }

    /** Who is here, and as which player. */
    @Synchronized fun seats(): List<Seat> { val now = System.currentTimeMillis(); return all.map { Seat(it.key, it.name, it.where, it.player, it.number, now - it.usedAt < 400) }.sortedBy { if (it.player < 0) 9 else it.player } }
    @Synchronized fun assign(key: String, player: Int) { val s = all.firstOrNull { it.key == key } ?: return; val was = out(s); s.rest(); s.player = player; Settings.player(key, player); publish(was); open(out(s)); publish(out(s)); changed() }
    /** A button in a menu: shows in the list whose it is. */
    @Synchronized fun note(device: Int) { (all.firstOrNull { it.device == device } ?: remote.takeIf { !isPad(InputDevice.getDevice(device)) })?.usedAt = System.currentTimeMillis() }

    /** A controller at another device; null when it is gone. */
    @Synchronized fun far(key: String, name: String, s: PadState?, shake: (Int, Int, Int) -> Unit) {
        val at = all.firstOrNull { it.key == key }
        if (s == null) { if (at != null) { all -= at; at.rest(); publish(out(at)); changed() }; return }
        val p = at ?: take(key, name, name, null) ?: return
        p.shake = shake
        if (s.buttons != 0) p.usedAt = System.currentTimeMillis()
        p.buttons = s.buttons; p.keys = s.cross; s.axes.copyInto(p.axes)
        publish(out(p))
    }

    /** Takes in what is here. The first place counts as plugged in from the start: many games look only once. */
    @Synchronized fun connect() {
        for (id in InputDevice.getDeviceIds()) if (isPad(InputDevice.getDevice(id))) of(id)
        if (!each) { open(0); publish(0) }
    }

    private fun publish(n: Int) {
        if (n < 0) return
        var buttons = 0; var cross = 0; val o = FloatArray(6)
        for (s in all) if (out(s) == n) {
            val a = s.axes
            buttons = buttons or s.buttons.let { if (Settings.swap && s !== remote) it and 0xf.inv() or (it and 0x5 shl 1) or (it and 0xa shr 1) else it }
            cross = cross or s.keys or s.hat
            // Of several the stick counts that is moved furthest. Near its middle it counts as let go; beyond that it still reaches everything.
            for (at in 0..2 step 2) { val far = hypot(a[at], a[at + 1]); if (far > DEAD) { val k = ((far - DEAD) / (1f - DEAD)).coerceAtMost(1f) / far; if (far * k > hypot(o[at], o[at + 1])) { o[at] = a[at] * k; o[at + 1] = a[at + 1] * k } } }
            for (at in 4..5) o[at] = maxOf(o[at], a[at])
        }
        way.tell(n, buttons, o[0], o[1], o[2], o[3], o[4], o[5], cross)
    }

    private fun direction(code: Int) = when (code) { KeyEvent.KEYCODE_DPAD_UP -> 1; KeyEvent.KEYCODE_DPAD_RIGHT -> 2; KeyEvent.KEYCODE_DPAD_DOWN -> 4; KeyEvent.KEYCODE_DPAD_LEFT -> 8; else -> 0 }

    /** False: not for the game. */
    @Synchronized fun key(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        if (!isPad(e.device)) return remote(e, down)
        val bit = when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> 0
            KeyEvent.KEYCODE_BUTTON_B -> 1
            KeyEvent.KEYCODE_BUTTON_X -> 2
            KeyEvent.KEYCODE_BUTTON_Y -> 3
            KeyEvent.KEYCODE_BUTTON_L1 -> 4
            KeyEvent.KEYCODE_BUTTON_R1 -> 5
            // Some controllers have "back" there.
            KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BACK -> 6
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> 7
            KeyEvent.KEYCODE_BUTTON_THUMBL -> 8
            KeyEvent.KEYCODE_BUTTON_THUMBR -> 9
            else -> -1
        }
        if (e.keyCode == KeyEvent.KEYCODE_BUTTON_MODE) { if (!down) { release(); menu(false) }; return true }
        val direction = direction(e.keyCode)
        val trigger = when (e.keyCode) { KeyEvent.KEYCODE_BUTTON_L2 -> 0; KeyEvent.KEYCODE_BUTTON_R2 -> 1; else -> -1 }
        if (bit < 0 && direction == 0 && trigger < 0) return false
        if (e.repeatCount > 0) return true
        val p = of(e.deviceId) ?: return true
        p.usedAt = System.currentTimeMillis()
        when {
            bit >= 0 -> p.buttons = if (down) p.buttons or (1 shl bit) else p.buttons and (1 shl bit).inv()
            direction != 0 -> p.keys = if (down) p.keys or direction else p.keys and direction.inv()
            else -> { p.triggers.key(trigger, down); p.triggers.put(p.axes) }
        }
        if (bit == 6 || bit == 7) { clock.removeCallbacks(held); if (p.buttons and (SELECT or START) == SELECT or START) clock.postDelayed(held, HELD_MS) }
        publish(out(p))
        return true
    }

    private fun remote(e: KeyEvent, down: Boolean): Boolean {
        val d = direction(e.keyCode)
        val b = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> 1; KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> START; else -> 0 }
        if (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_MENU) { if (!down) { release(); menu(true) }; return true }
        if (d == 0 && b == 0) return false
        if (e.repeatCount > 0) return true
        val p = remote; p.usedAt = System.currentTimeMillis(); open(out(p))
        if (down) { p.keys = p.keys or d; p.buttons = p.buttons or b } else { p.keys = p.keys and d.inv(); p.buttons = p.buttons and b.inv() }
        publish(out(p))
        return true
    }

    @Synchronized fun motion(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_CLASS_JOYSTICK == 0 || !isPad(e.device)) return false
        val p = of(e.deviceId) ?: return true
        fun has(axis: Int) = e.device?.getMotionRange(axis) != null
        p.axes[0] = e.getAxisValue(MotionEvent.AXIS_X)
        p.axes[1] = e.getAxisValue(MotionEvent.AXIS_Y)
        p.axes[2] = e.getAxisValue(if (has(MotionEvent.AXIS_Z)) MotionEvent.AXIS_Z else MotionEvent.AXIS_RX)
        p.axes[3] = e.getAxisValue(if (has(MotionEvent.AXIS_RZ)) MotionEvent.AXIS_RZ else MotionEvent.AXIS_RY)
        p.triggers.axes(maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)), maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)))
        p.triggers.put(p.axes)
        val x = e.getAxisValue(MotionEvent.AXIS_HAT_X); val y = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        p.hat = (if (y < -0.5f) 1 else 0) or (if (x > 0.5f) 2 else 0) or (if (y > 0.5f) 4 else 0) or (if (x < -0.5f) 8 else 0)
        publish(out(p))
        return true
    }

    /** Lets go of everything, so that no button stays pressed while the menu is open. */
    @Synchronized fun release() {
        clock.removeCallbacks(held)
        for (p in all) { if (p.vibrating) shake(p, 0, 0, 0); p.rest() }
        for (n in opened.indices) if (opened[n]) publish(n)
    }

    @Synchronized fun close() {
        clock.removeCallbacks(held)
        for (p in all) if (p.vibrating) shake(p, 0, 0, 0)
        for (n in opened.indices) if (opened[n]) way.close(n, true)
    }

    /** Player [n], or the controller of that number; both motors from 0 to 65535. */
    fun vibrate(n: Int, strong: Int, weak: Int, ms: Int) { for (p in synchronized(this) { all.filter { out(it) == n } }) shake(p, strong, weak, ms) }
    private fun shake(p: State, strong: Int, weak: Int, ms: Int) {
        p.shake?.let { it(strong, weak, ms); return }
        val device = p.device?.let { InputDevice.getDevice(it) } ?: return
        val stop = strong < 512 && weak < 512
        p.vibrating = !stop
        fun effect(power: Int) = VibrationEffect.createOneShot(ms.coerceIn(20, 10_000).toLong(), (power / 257).coerceIn(1, 255))
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val m = device.vibratorManager; val ids = m.vibratorIds
            when {
                ids.isEmpty() -> {}
                stop -> m.cancel()
                // Two motors: the left one is the strong one.
                ids.size >= 2 -> m.vibrate(CombinedVibration.startParallel().apply { if (strong >= 512) addVibrator(ids[0], effect(strong)); if (weak >= 512) addVibrator(ids[1], effect(weak)) }.combine())
                else -> m.vibrate(CombinedVibration.createParallel(effect(maxOf(strong, weak))))
            }
        } else {
            @Suppress("DEPRECATION") val v = device.vibrator
            if (v.hasVibrator()) if (stop) v.cancel() else v.vibrate(effect(maxOf(strong, weak)))
        }
    }
}

/** What a controller does: buttons and directions as in [Pads.Way], left stick, right stick, triggers. */
class PadState(val buttons: Int, val cross: Int, val axes: FloatArray)

/**
 * The two triggers of a controller. Some send how far they are pressed, some only that they are, and some say they
 * do the first and then do the second. So the presses count until a trigger has shown that it can do more.
 */
internal class Triggers {
    private val now = FloatArray(2)
    private var fine = false
    fun axes(left: Float, right: Float) { if (!fine && maxOf(left, right) < 0.02f) return; fine = true; now[0] = left; now[1] = right }
    fun key(which: Int, down: Boolean) { if (!fine) now[which] = if (down) 1f else 0f }
    fun release() = now.fill(0f)
    fun put(into: FloatArray) { into[4] = now[0]; into[5] = now[1] }
}
