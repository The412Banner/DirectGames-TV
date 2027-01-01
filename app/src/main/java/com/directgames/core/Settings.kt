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
    /** Devices the user has let in. */
    val allowed: Set<String> get() = kept.getStringSet("allowed", emptySet()).orEmpty()
    fun allow(id: String) { kept.edit().putStringSet("allowed", allowed + id).apply() }
    /** Which player a controller is, where the user has said so; -1 = none. */
    fun player(key: String): Int? = if (kept.contains("player:$key")) kept.getInt("player:$key", 0) else null
    fun player(key: String, n: Int) { kept.edit().putInt("player:$key", n).apply() }
    fun forgetDevices() { kept.edit().remove("allowed").apply() }
    /** What devices know this television by, whatever it is called. */
    fun number(make: () -> String): String = kept.getString("number", null) ?: make().also { kept.edit().putString("number", it).commit() }
    var tab by mutableStateOf(0); private set
    fun tab(n: Int) { tab = n; kept.edit().putInt("tab", n).apply() }
}
