package com.directgames.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Settings {
    private lateinit var kept: SharedPreferences
    fun open(c: Context) {
        kept = c.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        numbers = kept.getBoolean("numbers", false); region = kept.getString("region", null); swap = kept.getBoolean("swap", false); tab = kept.getInt("tab", 0)
    }

    /** Pictures a second and delay in a corner of the game. */
    var numbers by mutableStateOf(false); private set
    fun numbers(on: Boolean) { numbers = on; kept.edit().putBoolean("numbers", on).apply() }
    /** Where the consoles for streaming stand; null: where Microsoft thinks best. */
    var region by mutableStateOf<String?>(null); private set
    fun region(name: String?) { region = name; kept.edit().putString("region", name).apply() }
    /** A with B and X with Y. */
    var swap by mutableStateOf(false); private set
    fun swap(on: Boolean) { swap = on; kept.edit().putBoolean("swap", on).apply() }
    var tab by mutableStateOf(0); private set
    fun tab(n: Int) { tab = n; kept.edit().putInt("tab", n).apply() }
}
