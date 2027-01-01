package com.directgames.ui

import android.app.Activity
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.directgames.core.Updates
import com.directgames.core.Updates.State

/** At the top of every page while there is a new version. */
@Composable fun UpdatePill(a: Activity) {
    if (Updates.found == null) return
    Pill(when (Updates.state) { State.LOADING -> "Update ${(Updates.part * 100).toInt()} %"; State.READY -> "Install update"; else -> "Update" }) { Updates.show(a, false) }
}

/** What is new, and the way to get it. */
@Composable fun UpdatePage(a: Activity) {
    if (!Updates.open) return
    val n = Updates.found
    val s = Updates.state
    val main = remember { FocusRequester() }
    main.takes(Triple(n?.sum, s, Updates.looking))
    BackHandler { Updates.hide() }
    Box(Modifier.keeps().fillMaxSize().background(Color(0xCC05070C)), Alignment.Center) {
        Column(Modifier.width(620.dp).background(Panel, RoundedCornerShape(24.dp)).padding(32.dp)) {
            Title(if (n != null) "DirectGames-TV ${n.version}" else "DirectGames-TV ${Updates.have(a)}")
            Column(Modifier.padding(top = 12.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    n != null -> {
                        val many = n.news.size > 1
                        for ((v, l) in n.news.flatMap { (v, ls) -> ls.mapIndexed { i, l -> (if (many && i == 0) v else null) to l } }.take(8)) {
                            v?.let { Text(it, color = Cyan, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                            Text("•  $l", color = Color.White, fontSize = 16.sp)
                        }
                        if (s == State.LOADING) LinearProgressIndicator({ Updates.part }, Modifier.padding(top = 10.dp).fillMaxWidth().height(6.dp), gapSize = 0.dp, drawStopIndicator = {})
                    }
                    Updates.looking -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Updates.says == null -> Text("This is the newest version", color = Pale, fontSize = 17.sp)
                }
                Updates.says?.let { Text(it, color = Bad, fontSize = 16.sp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val first = Modifier.focusRequester(main)
                when {
                    n == null || s == State.LOADING -> Large("Close", first, main = false) { Updates.hide() }
                    s == State.READY -> Large("Install", first) { Updates.install(a) }
                    else -> Large(if (s == State.FAILED) "Try again" else "Update", first) { Updates.load(a) }
                }
                if (n != null && s != State.LOADING) Large("Later", main = false) { Updates.hide() }
                if (n != null) { Spacer(Modifier.weight(1f)); Text("${(n.size + 999_999) / 1_000_000} MB", color = Pale, fontSize = 15.sp) }
            }
        }
    }
}
