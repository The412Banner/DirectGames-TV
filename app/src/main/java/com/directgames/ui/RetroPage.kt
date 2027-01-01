package com.directgames.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.directgames.core.Drop
import com.directgames.core.Volumes
import com.directgames.retro.Console
import com.directgames.retro.Consoles
import com.directgames.retro.RetroActivity
import com.directgames.retro.RetroArt
import com.directgames.retro.RetroGame
import com.directgames.retro.RetroGames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.concurrent.thread

/** What the page shows instead of the consoles. */
sealed interface RetroView { data class Games(val c: Console) : RetroView; data object Add : RetroView; data object Send : RetroView }

object Retro {
    var view by mutableStateOf<RetroView?>(null); private set
    /** Where the remote goes back to on the page with the consoles. */
    var last by mutableStateOf<String?>(null)
    fun open(v: RetroView) { last = when (v) { is RetroView.Games -> v.c.id; RetroView.Add -> "add"; RetroView.Send -> "send" }; view = v }
    fun back() { view = null }
    private val life = MainScope()
    /** Looks through the folders again, then for covers. */
    fun look(console: String? = null) { life.launch { withContext(Dispatchers.IO) { runCatching { RetroGames.look() }.onFailure { android.util.Log.w("DirectGames-TV", "look", it) } }; thread(name = "covers") { RetroArt.all(console) } } }
}

@Composable fun RetroPage() {
    val c = LocalContext.current
    var allowed by remember { mutableStateOf(Volumes.allowed(c)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = Volumes.allowed(c); if (allowed) { Retro.last = "add"; Retro.look() } }
    if (!allowed) {
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            Title("Games of old consoles")
            Text("DirectGames-TV needs to see the files on this box", Modifier.padding(top = 10.dp, bottom = 22.dp), color = Pale, fontSize = 17.sp)
            Large("Allow") { ask.launch(Volumes.ASK) }
        }
        return
    }
    LaunchedEffect(Unit) { Retro.look() }
    when (val v = Retro.view) { null -> Shelves(); is RetroView.Games -> Games(v.c); RetroView.Add -> Folders(); RetroView.Send -> Send() }
}

@Composable private fun Shelves() {
    val focus = remember { FocusRequester() }
    val last0 = remember { Retro.last }
    if (last0 != null) focus.takes()
    fun at(key: String) = if (key == last0) Modifier.focusRequester(focus) else Modifier
    val c = LocalContext.current
    val games = RetroGames.games.filter { it.system.playable }
    val by = remember(games) { games.groupBy { it.console } }
    val last = remember(games) { games.filter { it.played > 0 }.sortedByDescending { it.played }.take(10) }
    LazyVerticalGrid(GridCells.Adaptive(190.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = EDGE, end = EDGE, top = 10.dp, bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Pill("Add a folder", modifier = at("add")) { Retro.open(RetroView.Add) }
                Pill("Send from phone or PC", modifier = at("send")) { Retro.open(RetroView.Send) }
                Pill("Look again") { Retro.look() }
                val l = RetroGames.looking
                Text(if (l != null) "Looking in $l…" else if (games.isEmpty()) "No games yet" else games(games.size), color = Pale, fontSize = 14.sp, maxLines = 1)
            }
        }
        if (last.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Title("Recently played", Modifier.padding(bottom = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(5.dp)) { items(last, key = { it.id }) { g -> Box(Modifier.width(120.dp)) { GameCover(g) { RetroActivity.open(c, g) } } } }
            }
        }
        items(Consoles.all.filter { it.id in by }, key = { it.id }) { s ->
            Column(at(s.id).fillMaxWidth().height(104.dp).choice(onClick = { Retro.open(RetroView.Games(s)) }).background(Brush.linearGradient(listOf(Color(s.colour), Color(s.colour).copy(alpha = 0.45f)))).padding(16.dp), Arrangement.Bottom) {
                Text(s.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(games(by.getValue(s.id).size), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
            }
        }
        // All there are, so that nobody thinks one is missing.
        val rest = Consoles.all.filter { it.id !in by }
        if (rest.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Title(if (by.isEmpty()) "Consoles" else "More consoles", Modifier.padding(top = 14.dp)) }
        items(rest, key = { it.id }) { s ->
            Column(at(s.id).fillMaxWidth().height(76.dp).choice(onClick = { Retro.open(RetroView.Games(s)) }).background(Color(s.colour).copy(alpha = 0.22f)).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.Center) {
                Text(s.title, color = Pale, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!s.playable) Text("Needs a stronger box", color = Pale.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable private fun GameCover(g: RetroGame, onClick: () -> Unit) { val n = RetroGames.art; val f = remember(n, g.id) { g.cover.takeIf { it.isFile } }; Cover(g.name, f, 0.75f, whole = true, onClick = onClick) }

@Composable private fun Games(s: Console) {
    val c = LocalContext.current
    val games = if (s.playable) RetroGames.games.filter { it.console == s.id } else emptyList()
    val focus = remember { FocusRequester() }
    focus.takes(s.id)
    BackHandler { Retro.back() }
    LaunchedEffect(s.id) { thread { RetroArt.all(s.id) } }
    LazyVerticalGrid(GridCells.Adaptive(126.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = EDGE, end = EDGE, top = 10.dp, bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Pill("‹ Consoles", modifier = if (games.isEmpty() && !s.playable) Modifier.focusRequester(focus) else Modifier) { Retro.back() }
                Title(s.title)
                val missing = RetroGames.missing(s)
                Text(if (!s.playable) "Needs a stronger box" else if (missing.isNotEmpty()) "needs a BIOS file: " + missing.joinToString { it.name.substringAfterLast('/') } else if (games.isEmpty()) "No games yet" else games(games.size), color = if (missing.isEmpty() || !s.playable) Pale else Bad, fontSize = 15.sp, maxLines = 1)
            }
        }
        if (games.isEmpty() && s.playable) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 20.dp), Arrangement.spacedBy(18.dp)) {
                Text("Your games for it end in " + (s.files.sorted() + if (s.zipped) listOf("zip", "7z") else emptyList()).distinct().joinToString(", ") { ".$it" }, color = Pale, fontSize = 17.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Large("Add a folder", Modifier.focusRequester(focus)) { Retro.open(RetroView.Add) }
                    Large("Send from phone or PC", main = false) { Retro.open(RetroView.Send) }
                }
            }
        }
        items(games, key = { it.id }) { g -> Box(if (g.id == games.first().id) Modifier.focusRequester(focus) else Modifier) { GameCover(g) { RetroActivity.open(c, g) } } }
    }
}

/** Walks through the box's folders. */
@Composable private fun Folders() {
    val c = LocalContext.current
    fun inside(d: File): List<Line> = listOf(Line("Use this folder") { RetroGames.add(d); Retro.back(); Retro.look() }) +
        d.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") && it.name != "Android" }.sortedBy { it.name.lowercase() }.map { f -> Line(f.name, page = { inside(f) }) }
    Lines("Where are your games?", Modifier.padding(horizontal = EDGE - 12.dp).widthIn(max = 640.dp).fillMaxHeight(), { Retro.back() }) { Volumes.all(c).map { (n, d) -> Line(n, page = { inside(d) }) } }
}

@Composable private fun Send() {
    var file by remember { mutableStateOf("") }
    var part by remember { mutableFloatStateOf(0f) }
    var count by remember { mutableIntStateOf(0) }
    val ui = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val drop = remember { Drop { n, p -> ui.post { file = n; part = p; if (p >= 1f) { count++; Retro.look() } } } }
    DisposableEffect(Unit) { onDispose { drop.close() } }
    BackHandler { Retro.back() }
    val address = remember { runCatching { drop.address }.getOrNull() }
    Row(Modifier.fillMaxSize().padding(horizontal = EDGE), Arrangement.spacedBy(56.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (address == null) Text("This box is not in a network", color = Bad, fontSize = 18.sp) else {
            Code(address, Modifier.size(240.dp))
            Column(Modifier.widthIn(max = 470.dp)) {
                Title("Scan this with your phone")
                Text("or open this address in the same Wi-Fi", Modifier.padding(top = 10.dp), color = Pale, fontSize = 17.sp)
                Text(address.removePrefix("http://"), Modifier.padding(vertical = 12.dp), color = Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (file.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Waiting for games", Modifier.padding(start = 12.dp), color = Pale, fontSize = 15.sp) }
                else { Text(file, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); LinearProgressIndicator({ part }, Modifier.padding(vertical = 8.dp).fillMaxWidth()); Text("$count received", color = Pale, fontSize = 14.sp, textAlign = TextAlign.Start) }
                Spacer(Modifier.height(18.dp))
                val focus = remember { FocusRequester() }
                focus.takes()
                Large("Done", Modifier.focusRequester(focus)) { Retro.back() }
            }
        }
    }
}
