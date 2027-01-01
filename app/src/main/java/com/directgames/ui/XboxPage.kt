package com.directgames.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.directgames.play.StreamActivity
import com.directgames.xbox.Account
import com.directgames.xbox.Catalog
import com.directgames.xbox.Cloud
import com.directgames.xbox.SignedOut
import com.directgames.xbox.XboxGame
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Xbox library as the pages show it. */
object Xbox {
    var name by mutableStateOf<String?>(null)
    var shelf by mutableStateOf<Catalog.Shelf?>(null); private set
    var loading by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null); private set
    var filter by mutableIntStateOf(0)
    var query by mutableStateOf("")
    /** The cover that was opened last: the remote goes back there. */
    var last by mutableStateOf("")
    /** Goes on when a page is left. */
    val life = kotlinx.coroutines.MainScope()
    private const val AFRESH = 6 * 3_600_000L

    fun open() { life.launch { withContext(Dispatchers.IO) { runCatching { Account.name to Catalog.kept() }.getOrNull() }?.let { name = it.first; if (it.first != null) shelf = it.second }; load() } }

    fun load(again: Boolean = false) {
        if (loading || name == null || !again && shelf?.let { System.currentTimeMillis() - it.at < AFRESH } == true) return
        loading = true; problem = null
        life.launch {
            try { shelf = withContext(Dispatchers.IO) { Catalog.read() } } catch (e: SignedOut) { name = null; shelf = null; problem = e.message } catch (e: Exception) { problem = (e as? java.io.IOException)?.message ?: "The games could not be read"; android.util.Log.w("DirectGames-TV", "xbox", e) } finally { loading = false }
        }
    }
    fun signOut() { life.launch { withContext(Dispatchers.IO) { runCatching { Cloud.forget() }; Account.signOut(); Catalog.forget() }; name = null; shelf = null; problem = null; filter = 0; query = "" } }
}

/** [back]: goes up when a game's page was closed. */
@Composable fun XboxPage(back: Int, onGame: (XboxGame) -> Unit) {
    val focus = remember { FocusRequester() }
    if (back > 0) focus.takes(back)
    fun at(key: String) = if (key == Xbox.last) Modifier.focusRequester(focus) else Modifier
    if (Xbox.name == null) { SignIn(); return }
    val shelf = Xbox.shelf
    if (shelf == null) {
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            val p = Xbox.problem
            if (p == null) { CircularProgressIndicator(); Text("Reading your games…", Modifier.padding(top = 16.dp), color = Pale, fontSize = 17.sp) }
            else { Text(p, color = Bad, fontSize = 18.sp, textAlign = TextAlign.Center); Spacer(Modifier.height(18.dp)); Large("Try again") { Xbox.load(true) } }
        }
        return
    }
    val shown = remember(shelf, Xbox.filter, Xbox.query) { shelf.games.filter { g -> (Xbox.filter == 0 || Xbox.filter == 1 && g.pass || Xbox.filter == 2 && g.own) && (Xbox.query.isBlank() || Xbox.query.trim().lowercase() in g.name.lowercase()) } }
    val recent = remember(shelf) { val by = shelf.games.associateBy { it.stream }; shelf.recent.mapNotNull { by[it] }.take(12) }
    LazyVerticalGrid(GridCells.Adaptive(126.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = EDGE, end = EDGE, top = 10.dp, bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (recent.isNotEmpty() && Xbox.query.isBlank() && Xbox.filter == 0) item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Title("Recently played", Modifier.padding(bottom = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(5.dp)) { items(recent, key = { it.stream }) { g -> Wide(g, at("r" + g.stream)) { Xbox.last = "r" + g.stream; onGame(g) } } }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                listOf("All", "Game Pass", "My games").forEachIndexed { i, t -> Pill(t, Xbox.filter == i) { Xbox.filter = i } }
                Search(Xbox.query) { Xbox.query = it }
                Text(if (Xbox.loading) "Looking for new games…" else games(shown.size), color = Pale, fontSize = 14.sp, maxLines = 1)
            }
        }
        items(shown, key = { it.product }) { g -> Cover(g.name, g.cover, modifier = at(g.product)) { Xbox.last = g.product; onGame(g) } }
    }
}

@Composable private fun Search(now: String, onText: (String) -> Unit) {
    val focus = LocalFocusManager.current
    var on by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    if (!on) { Pill(if (now.isBlank()) "Search" else "“$now”", now.isNotBlank()) { if (now.isNotBlank()) onText("") else on = true }; return }
    BasicTextField(now, onText, Modifier.focusRequester(field).width(240.dp).background(Color(0xFF1C2438), RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 10.dp), singleLine = true, textStyle = TextStyle(Color.White, 15.sp), cursorBrush = SolidColor(Cyan),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { on = false; focus.clearFocus() }))
    BackHandler { on = false }
    LaunchedEffect(Unit) { field.requestFocus() }
}

/** A game's cover, its name below it. [picture]: an address or a file; [whole]: nothing of it is cut off. */
@Composable fun Cover(name: String, picture: Any?, ratio: Float = 0.68f, modifier: Modifier = Modifier, whole: Boolean = false, onClick: () -> Unit) = Column {
    Box(modifier.fillMaxWidth().aspectRatio(ratio).choice(RoundedCornerShape(10.dp), 1.07f, onClick = onClick).background(Panel), Alignment.Center) {
        Text(name, Modifier.padding(8.dp), fontSize = 14.sp, textAlign = TextAlign.Center, color = Pale, maxLines = 5)
        if (picture != null) AsyncImage(picture, name, Modifier.fillMaxSize().background(Panel), contentScale = if (whole) ContentScale.Fit else ContentScale.Crop)
    }
    Text(name, Modifier.padding(top = 7.dp), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable private fun Wide(g: XboxGame, modifier: Modifier, onClick: () -> Unit) = Box(modifier.width(236.dp).aspectRatio(16f / 9).choice(RoundedCornerShape(12.dp), onClick = onClick).background(Panel)) {
    AsyncImage(g.wide?.replace("w=1280", "w=480") ?: g.cover, g.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Text(g.name, Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))).padding(start = 12.dp, end = 12.dp, top = 22.dp, bottom = 9.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable fun GamePage(g: XboxGame, onBack: () -> Unit) = Box(Modifier.keeps().fillMaxSize().background(Night)) {
    val c = LocalContext.current
    val focus = remember { FocusRequester() }
    focus.takes()
    BackHandler(onBack = onBack)
    AsyncImage(g.wide ?: g.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.8f)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x330B0F1A), Color(0xF20B0F1A)))))
    Column(Modifier.align(Alignment.BottomStart).padding(horizontal = EDGE, vertical = 44.dp).fillMaxWidth(0.75f)) {
        Text(g.name, fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
        Text(if (g.pass) "Xbox · Game Pass" else "Xbox · yours", Modifier.padding(top = 8.dp, bottom = 20.dp), color = Pale, fontSize = 17.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Large("Play", Modifier.focusRequester(focus)) { StreamActivity.open(c, g) }; Large("Back", main = false, onClick = onBack) }
    }
}

/** A code for the television, the sign-in on the phone. */
@Composable private fun SignIn() {
    var code by remember { mutableStateOf<Account.Code?>(null) }
    var problem by remember { mutableStateOf(Xbox.problem) }
    var busy by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(round) {
        if (round == 0) return@LaunchedEffect
        problem = null; busy = true; code = null
        try {
            val c = withContext(Dispatchers.IO) { Account.begin() }
            code = c; busy = false
            val end = System.currentTimeMillis() + c.seconds * 1000L
            var pause = c.interval * 1000L
            while (isActive && System.currentTimeMillis() < end) {
                delay(pause)
                when (try { withContext(Dispatchers.IO) { Account.poll(c) } } catch (e: java.net.SocketException) { Account.Step.WAITING }) {
                    Account.Step.DONE -> { Xbox.name = withContext(Dispatchers.IO) { Account.name }; Xbox.load(true); return@LaunchedEffect }
                    Account.Step.SLOWER -> pause += 5000
                    Account.Step.WAITING -> {}
                }
            }
            problem = "The code has run out"
        } catch (e: java.io.IOException) { problem = e.message } finally { busy = false }
        code = null
    }
    if (code != null) BackHandler { round = 0; code = null }
    Row(Modifier.fillMaxSize().padding(horizontal = EDGE), Arrangement.spacedBy(56.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        val c = code
        if (c != null) {
            Code(c.link, Modifier.size(250.dp))
            Column(Modifier.widthIn(max = 430.dp)) {
                Title("Scan this with your phone")
                Text("or open ${c.page.removePrefix("https://www.").removePrefix("https://")} on any device and enter", Modifier.padding(top = 10.dp), color = Pale, fontSize = 17.sp)
                Text(c.text, Modifier.padding(vertical = 14.dp), color = Cyan, fontSize = 46.sp, fontWeight = FontWeight.ExtraBold)
                Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Waiting for you to sign in", Modifier.padding(start = 12.dp), color = Pale, fontSize = 15.sp) }
            }
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Title("Xbox Cloud Gaming")
            Text("Play your Game Pass games on this TV", Modifier.padding(top = 10.dp, bottom = 22.dp), color = Pale, fontSize = 17.sp)
            if (busy) CircularProgressIndicator() else Large("Sign in") { round++ }
            problem?.let { Text(it, Modifier.padding(top = 18.dp), color = Bad, fontSize = 16.sp) }
        }
    }
}

/** [text] as a QR code. */
@Composable fun Code(text: String, modifier: Modifier) {
    val m = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0)) }
    Canvas(modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp)) {
        val s = size.minDimension / m.width
        for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) drawRect(Color.Black, Offset(x * s, y * s), Size(s + 0.5f, s + 0.5f))
    }
}
