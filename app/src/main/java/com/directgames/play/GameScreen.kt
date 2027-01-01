package com.directgames.play

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.directgames.beam.Hub
import com.directgames.beam.Seat
import com.directgames.core.Box
import com.directgames.core.Paths
import com.directgames.core.Settings
import com.directgames.ui.Line
import com.directgames.ui.PlayOverlay
import com.directgames.ui.Theme
import kotlin.math.roundToInt

/** What a streamed game and one for an old console have in common: picture, controllers, menu. */
abstract class GameScreen : ComponentActivity() {
    abstract val title: String
    open val art: Any? = null
    /** Null while nothing is going on. */
    var step by mutableStateOf<String?>("")
    var progress by mutableFloatStateOf(0f)
    var problem by mutableStateOf<String?>(null)
    var menu by mutableStateOf(false); private set
    var note by mutableStateOf<String?>(null); private set
    var numbers by mutableStateOf("")

    protected lateinit var view: SurfaceView
    protected var pads: Pads? = null
    protected val ui = Handler(Looper.getMainLooper())
    protected var leaving = false
    private var focus: AudioFocusRequest? = null

    /** A controller at another device. */
    fun far(key: String, name: String, s: PadState?, shake: (Int, Int, Int) -> Unit) { if (playing || s == null) pads?.far(key, name, s, shake) }
    /** For those who watch from elsewhere; null: this game cannot be watched. */
    open val source: com.directgames.beam.Source? get() = null
    /** A small picture of the game, as a JPEG. */
    fun small(then: (ByteArray) -> Unit) {
        if (!view.holder.surface.isValid || view.width <= 0 || step != null) return
        val b = android.graphics.Bitmap.createBitmap(400, (400 * view.height / view.width).coerceIn(100, 400), android.graphics.Bitmap.Config.ARGB_8888)
        runCatching { android.view.PixelCopy.request(view, b, { r -> if (r == android.view.PixelCopy.SUCCESS) then(java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, it) }.toByteArray()); b.recycle() }, ui) }
    }
    /** Who is which player; the same list for every game. */
    open val seats: List<Seat> get() = pads?.seats().orEmpty()
    open fun assign(key: String, player: Int) { pads?.assign(key, player) }
    protected fun players() = Line("Players", page = { seats.map { s -> Line(s.name + if (s.where != "TV" && s.where != s.name) " · ${s.where}" else "", now = (if (s.busy) "●  " else "") + if (s.player < 0) "Off" else "Player ${s.player + 1}", choices = (0..3).map { "$it" to "Player ${it + 1}" } + ("-1" to "Off"), chosen = "${s.player}") { assign(s.key, it.toInt()) } } })
    fun shake(n: Int, strong: Int, weak: Int, ms: Int) { pads?.vibrate(n, strong, weak, ms) }
    override fun onStart() { super.onStart(); Hub.screen = this; Hub.start(this) }
    override fun onStop() { super.onStop(); if (Hub.screen === this) Hub.screen = null; Hub.stop() }

    abstract fun lines(): List<Line>
    abstract fun surface(s: Surface?)
    abstract fun quit()
    protected open fun paused(on: Boolean) {}
    /** The picture's width by its height; 0: all there is. */
    protected open val shape get() = 16f / 9

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Paths.open(this); Settings.open(this); Box.open(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        // The television's game mode: less delay, where box and television know it.
        if (Build.VERSION.SDK_INT >= 30) window.setPreferMinimalPostProcessing(true)
        view = SurfaceView(this).apply {
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(h: SurfaceHolder) {}
                override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) = surface(h.surface)
                override fun surfaceDestroyed(h: SurfaceHolder) = surface(null)
            })
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
            addView(ComposeView(this@GameScreen).apply { setContent { Theme { PlayOverlay(this@GameScreen) } } }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> post { fit() } }
        })
        val sound = getSystemService(AudioManager::class.java)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build()).build().also { sound.requestAudioFocus(it) }
    }

    protected fun fit() {
        val box = view.parent as? View ?: return
        val w = box.width; val h = box.height
        if (w <= 0 || h <= 0) return
        val a = shape
        val (x, y) = if (a <= 0f) w to h else if (w > h * a) (h * a).roundToInt() to h else w to (w / a).roundToInt()
        val p = view.layoutParams as FrameLayout.LayoutParams
        if (p.width != x || p.height != y) view.layoutParams = p.apply { width = x; height = y }
    }

    fun open() = ui.post { if (!menu && !leaving && step == null && problem == null) { pads?.release(); menu = true; paused(true) } }
    fun close() { if (menu) { menu = false; paused(false) } }
    fun tell(what: String) { note = what; ui.removeCallbacks(quiet); ui.postDelayed(quiet, 2500) }
    private val quiet = Runnable { note = null }

    /** Goes up with each button in the menu: the list of players shows whose it was. */
    var pressed by androidx.compose.runtime.mutableIntStateOf(0); private set
    protected val playing get() = !menu && step == null && problem == null && !leaving

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (playing && pads?.key(e) == true) return true
        // The button that opened the menu closes it. Left alone, Android would take it for the way to its home screen.
        if (menu && e.action == KeyEvent.ACTION_DOWN) { pads?.note(e.deviceId); pressed++ }
        if (e.keyCode == KeyEvent.KEYCODE_BUTTON_MODE) { if (menu && e.action == KeyEvent.ACTION_UP && !e.isCanceled) close(); return true }
        return super.dispatchKeyEvent(Pads.plain(e))
    }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean = playing && pads?.motion(e) == true || super.dispatchGenericMotionEvent(e)

    override fun onDestroy() { super.onDestroy(); ui.removeCallbacksAndMessages(null); focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) } }
}
