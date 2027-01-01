package com.directgames.core

import android.content.Context
import java.io.File

object Paths {
    lateinit var files: File; private set
    val covers get() = File(files, "covers").apply { mkdirs() }
    fun open(c: Context) { files = c.applicationContext.filesDir }
}
