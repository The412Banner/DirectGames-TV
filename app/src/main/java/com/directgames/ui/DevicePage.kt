package com.directgames.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.directgames.beam.Beam

/** Waits for a game that runs on a phone or handheld. */
@Composable fun DevicePage() {
    val c = LocalContext.current
    LifecycleStartEffect(Unit) { Beam.wait(c); onStopOrDispose { Beam.rest(c) } }
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Title("Play from your phone or handheld")
        Text("In DirectGames, open a game's menu and choose this TV", Modifier.padding(top = 10.dp), color = Pale, fontSize = 17.sp)
        Text(Beam.name, Modifier.padding(vertical = 20.dp), color = Cyan, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
        Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text("Waiting", Modifier.padding(start = 12.dp), color = Pale, fontSize = 15.sp) }
        Beam.problem?.let { Text(it, Modifier.padding(top = 18.dp), color = Bad, fontSize = 16.sp) }
    }
}
