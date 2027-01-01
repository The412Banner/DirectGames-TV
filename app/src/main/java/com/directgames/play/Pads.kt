package com.directgames.play

import android.os.CombinedVibration
import android.os.VibrationEffect
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.directgames.core.Settings
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Controllers, up to four, and the television's remote, which plays along as the first one. From DirectGames
 * (play/Pads.kt). [menu]: Select and Start were held together, or the controller's middle button was pressed.
 */
class Pads(private val way: Way, private val menu: () -> Unit) {
    /** Where the controllers' states go. Directions: 1 up, 2 right, 4 down, 8 left; a stick goes to the right and down. */
    interface Way {
        fun open(n: Int)
        fun tell(n: Int, buttons: Int, lx: Float, ly: Float, rx: Float, ry: Float, l2: Float, r2: Float, directions: Int)
        fun close(n: Int, opened: Boolean)
    }

    companion object {
        const val PLACES = 4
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

    private class State(val device: Int, /** One at another device: its player there. */ val far: Int = -1) {
        var shake: ((Int, Int, Int) -> Unit)? = null
        var buttons = 0
        var keys = 0
        var hat = 0
        val axes = FloatArray(6)
        val triggers = Triggers()
        var vibrating = false
    }

    private val places = arrayOfNulls<State>(PLACES)
    private val opened = BooleanArray(PLACES)
    private var remoteButtons = 0
    private var remoteKeys = 0
    private val clock = android.os.Handler(android.os.Looper.getMainLooper())
    private val held = Runnable { release(); menu() }

    private fun open(n: Int) { if (!opened[n]) { opened[n] = true; way.open(n) } }

    private fun place(device: Int): Int {
        places.indexOfFirst { it?.device == device }.let { if (it >= 0) return it }
        val free = places.indexOfFirst { it == null || it.far < 0 && InputDevice.getDevice(it.device) == null }
        if (free < 0) return -1
        places[free] = State(device)
        open(free)
        return free
    }

    /** A controller at another device, as player [n] (from 0); null when it is gone. */
    @Synchronized fun far(n: Int, s: PadState?, shake: (Int, Int, Int) -> Unit) {
        var at = places.indexOfFirst { it?.far == n }
        if (s == null) { if (at >= 0) { places[at]!!.let { it.buttons = 0; it.keys = 0; it.axes.fill(0f) }; publish(at); places[at] = null }; return }
        if (at < 0) {
            at = if (places.getOrNull(n).let { it == null || it.far < 0 && InputDevice.getDevice(it.device) == null }) n else places.indexOfFirst { it == null }
            if (at < 0) return
            places[at] = State(-1, n); open(at)
        }
        val p = places[at]!!; p.shake = shake
        p.buttons = s.buttons; p.keys = s.cross; s.axes.copyInto(p.axes)
        publish(at)
    }

    /** Takes in what is here. The first place counts as plugged in from the start: many games look only once. */
    @Synchronized fun connect() {
        for (id in InputDevice.getDeviceIds()) if (isPad(InputDevice.getDevice(id))) place(id)
        open(0); publish(0)
    }

    private fun publish(n: Int) {
        val p = places[n]
        val a = p?.axes ?: FloatArray(6)
        // A stick near its middle counts as let go; beyond that it still reaches everything.
        fun calm(at: Int): Pair<Float, Float> { val far = hypot(a[at], a[at + 1]); if (far <= DEAD) return 0f to 0f; val k = ((far - DEAD) / (1f - DEAD)).coerceAtMost(1f) / far; return a[at] * k to a[at + 1] * k }
        val (lx, ly) = calm(0); val (rx, ry) = calm(2)
        val first = n == 0
        val b = (p?.buttons ?: 0).let { if (Settings.swap) it and 0xf.inv() or (it and 0x5 shl 1) or (it and 0xa shr 1) else it }
        way.tell(n, b or if (first) remoteButtons else 0, lx, ly, rx, ry, a[4], a[5], (p?.let { it.keys or it.hat } ?: 0) or if (first) remoteKeys else 0)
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
        if (e.keyCode == KeyEvent.KEYCODE_BUTTON_MODE) { if (!down) { release(); menu() }; return true }
        val direction = direction(e.keyCode)
        val trigger = when (e.keyCode) { KeyEvent.KEYCODE_BUTTON_L2 -> 0; KeyEvent.KEYCODE_BUTTON_R2 -> 1; else -> -1 }
        if (bit < 0 && direction == 0 && trigger < 0) return false
        if (e.repeatCount > 0) return true
        val n = place(e.deviceId)
        val p = places.getOrNull(n) ?: return true
        when {
            bit >= 0 -> p.buttons = if (down) p.buttons or (1 shl bit) else p.buttons and (1 shl bit).inv()
            direction != 0 -> p.keys = if (down) p.keys or direction else p.keys and direction.inv()
            else -> { p.triggers.key(trigger, down); p.triggers.put(p.axes) }
        }
        if (bit == 6 || bit == 7) { clock.removeCallbacks(held); if (p.buttons and (SELECT or START) == SELECT or START) clock.postDelayed(held, HELD_MS) }
        publish(n)
        return true
    }

    private fun remote(e: KeyEvent, down: Boolean): Boolean {
        val d = direction(e.keyCode)
        val b = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> 1; KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> START; else -> 0 }
        if (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_MENU) { if (!down) { release(); menu() }; return true }
        if (d == 0 && b == 0) return false
        if (e.repeatCount > 0) return true
        if (down) { remoteKeys = remoteKeys or d; remoteButtons = remoteButtons or b } else { remoteKeys = remoteKeys and d.inv(); remoteButtons = remoteButtons and b.inv() }
        publish(0)
        return true
    }

    @Synchronized fun motion(e: MotionEvent): Boolean {
        if (e.source and InputDevice.SOURCE_CLASS_JOYSTICK == 0 || !isPad(e.device)) return false
        val n = place(e.deviceId)
        val p = places.getOrNull(n) ?: return true
        fun has(axis: Int) = e.device?.getMotionRange(axis) != null
        p.axes[0] = e.getAxisValue(MotionEvent.AXIS_X)
        p.axes[1] = e.getAxisValue(MotionEvent.AXIS_Y)
        p.axes[2] = e.getAxisValue(if (has(MotionEvent.AXIS_Z)) MotionEvent.AXIS_Z else MotionEvent.AXIS_RX)
        p.axes[3] = e.getAxisValue(if (has(MotionEvent.AXIS_RZ)) MotionEvent.AXIS_RZ else MotionEvent.AXIS_RY)
        p.triggers.axes(maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)), maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)))
        p.triggers.put(p.axes)
        val x = e.getAxisValue(MotionEvent.AXIS_HAT_X); val y = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        p.hat = (if (y < -0.5f) 1 else 0) or (if (x > 0.5f) 2 else 0) or (if (y > 0.5f) 4 else 0) or (if (x < -0.5f) 8 else 0)
        publish(n)
        return true
    }

    /** Lets go of everything, so that no button stays pressed while the menu is open. */
    @Synchronized fun release() {
        clock.removeCallbacks(held)
        remoteButtons = 0; remoteKeys = 0
        for ((n, p) in places.withIndex()) { if (p != null) { if (p.vibrating) vibrate(n, 0, 0, 0); p.buttons = 0; p.keys = 0; p.hat = 0; p.axes.fill(0f); p.triggers.release() }; if (opened[n]) publish(n) }
    }

    @Synchronized fun close() {
        clock.removeCallbacks(held)
        for ((n, p) in places.withIndex()) { if (p?.vibrating == true) vibrate(n, 0, 0, 0); way.close(n, opened[n]) }
    }

    /** Both motors from 0 to 65535. */
    fun vibrate(n: Int, strong: Int, weak: Int, ms: Int) {
        val p = places.getOrNull(n) ?: return
        p.shake?.let { it(strong, weak, ms); return }
        val device = InputDevice.getDevice(p.device) ?: return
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
