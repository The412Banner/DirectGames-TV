package com.directgames.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.directgames.core.Settings
import com.directgames.play.GameScreen

/** What lies above a running game: loading, the menu, numbers. */
@Composable fun PlayOverlay(a: GameScreen) = Box(Modifier.fillMaxSize()) {
    val step = a.step; val problem = a.problem
    if (step != null || problem != null) {
        Box(Modifier.fillMaxSize().background(Night))
        a.art?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.55f) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x330B0F1A), Night))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = EDGE, vertical = 44.dp).fillMaxWidth(0.7f)) {
            Text(a.title, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
            if (problem != null) {
                val focus = remember { FocusRequester() }
                focus.takes()
                BackHandler { a.quit() }
                Text(problem, Modifier.padding(top = 10.dp, bottom = 20.dp), color = Bad, fontSize = 18.sp)
                Large("Back", Modifier.focusRequester(focus)) { a.quit() }
            } else {
                BackHandler { a.quit() }
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (a.progress > 0f) LinearProgressIndicator({ a.progress }, Modifier.width(220.dp)) else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(step.orEmpty().ifEmpty { "Starting…" }, Modifier.padding(start = 14.dp), color = Pale, fontSize = 18.sp)
                }
            }
        }
    }
    if (a.menu) {
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xF20B0F1A), Color(0x660B0F1A)))))
        Lines(a.title, Modifier.padding(start = EDGE - 12.dp, top = EDGE_TOP, bottom = EDGE_TOP).width(430.dp), { a.close() }, { a.lines() })
    }
    if (Settings.numbers && step == null && problem == null && a.numbers.isNotEmpty())
        Text(a.numbers, Modifier.align(Alignment.TopEnd).padding(top = EDGE_TOP, end = EDGE).background(Color(0x99000000), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 14.sp)
    AskDevice()
    a.note?.let { Text(it, Modifier.align(Alignment.BottomCenter).padding(bottom = 44.dp).background(Color(0xE0101A2C), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 10.dp), fontSize = 16.sp, textAlign = TextAlign.Center) }
}
