package com.directgames.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** What the app runs on. Many boxes have a 64-bit processor and a 32-bit Android. */
object Box {
    /** The engines' name for it. */
    val abi: String = if (android.os.Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"
    var memory = 0L; private set
    /** A few small cores and little memory: engines start with what is easy. */
    val small get() = abi == "armeabi-v7a" || memory < 5_000_000_000L
    val strong get() = !small && memory > 7_000_000_000L
    val name: String get() = if (Build.MODEL.startsWith(Build.MANUFACTURER, true)) Build.MODEL else "${Build.MANUFACTURER} ${Build.MODEL}"

    fun open(c: Context) { memory = ActivityManager.MemoryInfo().also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem }
}
