package com.directgames.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay

val Night = Color(0xFF0B0F1A)
val Cyan = Color(0xFF22D3EE)
val Indigo = Color(0xFF6366F1)
val Panel = Color(0xFF151C2E)
val Ink = Color(0xFF00252C)
val Pale = Color(0xFFB6C2D9)
val Bad = Color(0xFFFF8A8A)
/** What a television may cut off at its edges. */
val EDGE = 48.dp
val EDGE_TOP = 26.dp

@Composable fun Theme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Cyan, onPrimary = Ink, secondary = Indigo, background = Night, onBackground = Color.White, surface = Color(0xFF131A2A), onSurface = Color.White, onSurfaceVariant = Pale),
) { CompositionLocalProvider(LocalContentColor provides Color.White, content = content) }

/** Something to choose: a bright ring where the remote stands. */
fun Modifier.choice(shape: Shape = RoundedCornerShape(12.dp), grow: Float = 1.05f, onFocus: () -> Unit = {}, onClick: () -> Unit): Modifier = composed {
    val inside = remember { MutableInteractionSource() }
    val on by inside.collectIsFocusedAsState()
    val size by animateFloatAsState(if (on) grow else 1f, tween(110), label = "")
    LaunchedEffect(on) { if (on) onFocus() }
    zIndex(if (on) 1f else 0f).graphicsLayer { scaleX = size; scaleY = size }.border(3.dp, if (on) Color.White else Color.Transparent, shape).clip(shape).clickable(inside, null, onClick = onClick)
}

/** The remote stays on this page until it is closed, whatever lies beneath it. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.keeps(): Modifier = focusProperties { onExit = { cancelFocusChange() } }.focusGroup()

/** Coming here from elsewhere, the remote starts at [first] and not at whatever lies nearest. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.starts(first: FocusRequester): Modifier = focusProperties { onEnter = { runCatching { first.requestFocus() } } }.focusGroup()

/** Gets the remote once the page stands. */
@Composable fun FocusRequester.takes(key: Any? = Unit) {
    // A page that came up while another app was in front gets it when it is seen.
    val seen = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    var done by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key, seen) { if (seen && !done) repeat(10) { delay(40); if (runCatching { requestFocus() }.isSuccess) { done = true; return@LaunchedEffect } } }
}

@Composable fun Pill(text: String, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.choice(RoundedCornerShape(50), 1.06f, onClick = onClick).background(if (on) Cyan else Color(0xFF1C2438)).padding(horizontal = 20.dp, vertical = 9.dp), Alignment.Center) { Text(text, color = if (on) Ink else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1) }

@Composable fun Large(text: String, modifier: Modifier = Modifier, main: Boolean = true, onClick: () -> Unit) =
    Box(modifier.choice(RoundedCornerShape(14.dp), 1.06f, onClick = onClick).background(if (main) Brush.horizontalGradient(listOf(Cyan, Color(0xFF38BDF8))) else Brush.horizontalGradient(listOf(Color(0xFF1C2438), Color(0xFF1C2438)))).padding(horizontal = 30.dp, vertical = 13.dp), Alignment.Center) { Text(text, color = if (main) Ink else Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp) }

@Composable fun Title(text: String, modifier: Modifier = Modifier) = Text(text, modifier, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)

fun games(n: Int) = if (n == 1) "1 game" else "$n games"

private val GAMES = Brush.horizontalGradient(listOf(Color(0xFF7C7BFF), Cyan))
@Composable fun Name() = Text(buildAnnotatedString { append("Direct"); withStyle(SpanStyle(brush = GAMES)) { append("Games") }; withStyle(SpanStyle(color = Pale)) { append("-TV") } }, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)

// ---- lists to choose from, in the settings and in a game's menu

/** One line: does something, opens [page], or offers [choices] (value to text). */
class Line(val text: String, val now: String? = null, val page: (() -> List<Line>)? = null, val choices: List<Pair<String, String>>? = null, val chosen: String? = null, val bad: Boolean = false, val act: (String) -> Unit = {})

/** [first]: the lines, read again after each choice. [leave]: back from the first page. */
@Composable fun Lines(title: String, modifier: Modifier = Modifier, leave: (() -> Unit)?, first: () -> List<Line>) {
    class Page(val title: String, val lines: () -> List<Line>, val chosen: Int = 0) { var at = -1 }
    val pages = remember { mutableStateListOf(Page(title, first)) }
    var again by remember { mutableIntStateOf(0) }
    val page = pages.last()
    fun back() { pages.removeAt(pages.lastIndex); again++ }
    if (pages.size > 1) androidx.activity.compose.BackHandler { back() } else if (leave != null) androidx.activity.compose.BackHandler(onBack = leave)
    key(page) {
        val all = remember(again) { page.lines() }
        val start = (if (page.at >= 0) page.at else page.chosen).coerceIn(0, (all.size - 1).coerceAtLeast(0))
        val list = androidx.compose.foundation.lazy.rememberLazyListState((start - 3).coerceAtLeast(0))
        val focus = remember { FocusRequester() }
        if (leave != null || pages.size > 1 || page.at >= 0) focus.takes()
        Column(modifier) {
            Title(if (pages.size > 1) page.title else title, Modifier.padding(start = 14.dp, bottom = 10.dp))
            LazyColumn(state = list, contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(all) { i, l ->
                    Row((if (i == start) Modifier.focusRequester(focus) else Modifier).fillMaxWidth().choice(grow = 1.02f, onFocus = { page.at = i }) {
                        when {
                            l.page != null -> pages += Page(l.text, l.page)
                            l.choices != null -> pages += Page(l.text, { l.choices.map { (v, t) -> Line(t, now = if (v == l.chosen) "✓" else null) { l.act(v); back() } } }, l.choices.indexOfFirst { it.first == l.chosen })
                            else -> { l.act(""); again++ }
                        }
                    }.background(Color(0xFF1A2236)).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(l.text, Modifier.weight(1f), color = if (l.bad) Bad else Color.White, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        (l.now ?: if (l.page != null) "›" else null)?.let { Text(it, Modifier.padding(start = 12.dp).widthIn(max = 260.dp), color = if (it == "✓") Cyan else Pale, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}
