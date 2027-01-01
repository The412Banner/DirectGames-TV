package com.directgames.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import com.directgames.beam.Hub

/** Waits for a game that runs on a phone or handheld. */
@Composable fun DevicePage() {
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Title("Play from your phone or handheld")
        Text("Open the TV page in DirectGames and connect to", Modifier.padding(top = 10.dp), color = Pale, fontSize = 17.sp)
        Text(Hub.name, Modifier.padding(vertical = 20.dp), color = Cyan, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
        if (Hub.linked.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Waiting", Modifier.padding(start = 12.dp), color = Pale, fontSize = 15.sp) }
        else for (n in Hub.linked) Text("✓  $n is connected. Start a game on it", color = Color(0xFF34D399), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        for (g in Hub.guests) Text(g, Modifier.padding(top = 8.dp), color = Cyan, fontSize = 16.sp)
        Hub.problem?.let { Text(it, Modifier.padding(top = 18.dp), color = Bad, fontSize = 16.sp) }
    }
}

/** Over every page: may this device show games here, and play along? */
@Composable fun AskDevice() {
    val d = Hub.asks ?: return
    val focus = remember(d.id) { FocusRequester() }
    focus.takes(d.id)
    BackHandler { Hub.answer(false) }
    Box(Modifier.keeps().fillMaxSize().background(Color(0xCC05070C)), Alignment.Center) {
        Column(Modifier.background(Color(0xFF151C2E), RoundedCornerShape(24.dp)).padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Title("Let ${d.name} in?")
            Text("It can show its games on this TV and play along", Modifier.padding(top = 10.dp, bottom = 24.dp), color = Pale, fontSize = 17.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Large("Allow", Modifier.focusRequester(focus)) { Hub.answer(true) }; Large("No", main = false) { Hub.answer(false) } }
        }
    }
}
