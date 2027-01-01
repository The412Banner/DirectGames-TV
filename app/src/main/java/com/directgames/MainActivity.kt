package com.directgames

import android.app.Application
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.directgames.beam.Hub
import com.directgames.core.Box
import com.directgames.core.Paths
import com.directgames.core.Settings
import com.directgames.core.Updates
import com.directgames.play.Pads
import com.directgames.retro.RetroGames
import com.directgames.ui.Home
import com.directgames.ui.Theme
import com.directgames.ui.Xbox

class App : Application(), ImageLoaderFactory {
    override fun onCreate() { super.onCreate(); Paths.open(this); Settings.open(this); Box.open(this) }
    /** Boxes have little memory: covers need no more than two bytes a point. */
    override fun newImageLoader() = ImageLoader.Builder(this).allowRgb565(true).crossfade(false).memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.15).build() }.build()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Opened anew over a game that waits, as the button after an installation does: the game is what was meant.
        if (!isTaskRoot && intent.action == android.content.Intent.ACTION_MAIN) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        RetroGames.open(this)
        if (state == null) Xbox.open()
        setContent { Theme { Home(this) } }
    }
    /** A game may have been played, which changes what was last. */
    override fun onRestart() { super.onRestart(); RetroGames.open(this) }
    override fun onStart() { super.onStart(); Hub.start(this); Updates.visit(this) }
    override fun onStop() { super.onStop(); Hub.stop() }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean = super.dispatchKeyEvent(Pads.plain(e))
}
