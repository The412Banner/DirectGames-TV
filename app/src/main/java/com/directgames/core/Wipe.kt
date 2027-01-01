package com.directgames.core

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** Deletes a folder. A link in it is taken away, never followed. */
object Wipe {
    fun folder(d: File) {
        if (Files.isDirectory(d.toPath(), LinkOption.NOFOLLOW_LINKS)) d.listFiles().orEmpty().forEach { folder(it) }
        Files.deleteIfExists(d.toPath())
    }
}
