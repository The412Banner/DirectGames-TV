package com.directgames.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.directgames.core.Box as Device
import com.directgames.core.Settings
import com.directgames.core.Updates
import com.directgames.retro.Consoles
import com.directgames.retro.RetroEngines
import com.directgames.retro.RetroGames
import com.directgames.xbox.Cloud
import com.directgames.xbox.XboxGame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun Home(activity: android.app.Activity) {
    var game by remember { mutableStateOf<XboxGame?>(null) }
    var back by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF141B30), Night, Night)))) {
        // The page below stays, so that the remote is where it was.
        Column(Modifier.fillMaxSize().padding(top = EDGE_TOP)) {
            Row(Modifier.starts(focus).fillMaxWidth().padding(horizontal = EDGE).padding(bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Name()
                Spacer(Modifier.width(18.dp))
                listOf("Xbox", "Retro", "My device", "Settings").forEachIndexed { i, t -> Pill(t, Settings.tab == i, if (i == Settings.tab) Modifier.focusRequester(focus) else Modifier) { Settings.tab(i) } }
                Spacer(Modifier.weight(1f))
                UpdatePill(activity)
                Xbox.name?.let { Text(it, color = Pale, fontSize = 15.sp, maxLines = 1) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { when (Settings.tab) { 0 -> XboxPage(back) { game = it }; 1 -> RetroPage(); 2 -> DevicePage(); else -> SettingsPage() } }
        }
        AskDevice()
        game?.let { g -> GamePage(g) { game = null; back++ } }
        UpdatePage(activity)
    }
    focus.takes()
}

@Composable private fun SettingsPage() {
    val c = LocalContext.current
    var regions by remember { mutableStateOf<List<Cloud.Region>>(emptyList()) }
    LaunchedEffect(Xbox.name) { regions = if (Xbox.name == null) emptyList() else withContext(Dispatchers.IO) { runCatching { Cloud.regions() }.getOrDefault(emptyList()) } }
    key(Xbox.name, regions) {
        Lines("Settings", Modifier.padding(horizontal = EDGE - 12.dp).widthIn(max = 660.dp).fillMaxHeight(), null) {
            listOfNotNull(
                Xbox.name?.let { n -> Line("Xbox account", now = n, page = { listOf(Line("Sign out", bad = true) { Xbox.signOut() }) }) },
                Line("Xbox server", now = Settings.region ?: "Automatic", choices = listOf("" to "Automatic") + regions.map { it.name to it.name + if (it.usual) " (nearest)" else "" }, chosen = Settings.region ?: "") { Settings.region(it.ifEmpty { null }) }.takeIf { regions.isNotEmpty() },
                Line("Numbers on the screen", now = if (Settings.numbers) "On" else "Off") { Settings.numbers(!Settings.numbers) },
                Line("Swap A/B and X/Y", now = if (Settings.swap) "On" else "Off") { Settings.swap(!Settings.swap) },
                Line("Game folders", now = "${RetroGames.folders.size}", page = { RetroGames.folders.map { f -> Line(f.path, now = Consoles.of(f.console)?.title, page = if (f.path == RetroGames.roms.path) null else ({ listOf(Line("Remove from the list", bad = true) { RetroGames.remove(f) }) })) } }),
                Line("Forget all devices", bad = true) { Settings.forgetDevices() }.takeIf { Settings.allowed.isNotEmpty() },
                Line("Engines", now = "${Consoles.cores.values.count(RetroEngines::here)}", page = { Consoles.cores.values.filter(RetroEngines::here).map { e -> Line(e.title, now = "${RetroEngines.size(e) / 1_000_000} MB", page = { listOf(Line("Delete", bad = true) { RetroEngines.remove(e) }) }) }.ifEmpty { listOf(Line("They come with the first game") {}) } }),
                Line("Look for an update", now = Updates.have(c)) { Updates.show(c, true) },
                Line("About", page = { about(c) }),
            )
        }
    }
}

private fun about(c: Context) = listOf(
    Line("DirectGames-TV", now = c.packageManager.getPackageInfo(c.packageName, 0).versionName),
    Line(Device.name, now = "Android ${android.os.Build.VERSION.RELEASE} · ${if (Device.abi == "arm64-v8a") "64" else "32"}-bit · ${Device.memory / 1_000_000_000} GB"),
    Line("Free software", now = "GPL-3.0"),
    Line("Streaming after", now = "Greenlight (unknownskl), Better xCloud (redphx)"),
    Line("Engines", now = "libretro and the emulators' authors"),
)
