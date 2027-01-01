package com.directgames.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File

/** Where games can lie: the box's own storage, and sticks and cards in it. */
object Volumes {
    val ASK = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    fun allowed(c: Context) = ASK.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun all(c: Context): List<Pair<String, File>> {
        val own = Environment.getExternalStorageDirectory()
        val out = linkedMapOf(own.path to ("This box" to own))
        for (v in c.getSystemService(StorageManager::class.java).storageVolumes) {
            if (v.isPrimary) continue
            val d = if (Build.VERSION.SDK_INT >= 30) v.directory else v.uuid?.let { File("/storage/$it") }
            if (d != null && d.canRead()) out[d.path] = (v.getDescription(c) ?: d.name) to d
        }
        for (d in File("/storage").listFiles().orEmpty()) if (d.name != "emulated" && d.name != "self" && d.canRead() && d.isDirectory) out.putIfAbsent(d.path, d.name to d)
        return out.values.toList()
    }
}
