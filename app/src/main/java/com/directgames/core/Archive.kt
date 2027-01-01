package com.directgames.core

import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

object Archive {
    /** Lays a zip out in [to]. Names that lead out of it are refused. */
    fun unpack(from: InputStream, to: File) {
        val home = to.canonicalPath + File.separator
        ZipInputStream(from).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val f = File(to, e.name)
                if (!(f.canonicalPath + File.separator).startsWith(home)) throw IOException("The archive is damaged")
                if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it, 1 shl 16) } }
            }
        }
    }

    /** All files of a 7z, without its folders. */
    fun seven(from: File, to: File) {
        SevenZFile.builder().setFile(from).get().use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val name = File(e.name.replace('\\', '/')).name
                if (name.isEmpty() || name == "." || name == "..") continue
                File(to, name).outputStream().use { o -> val b = ByteArray(1 shl 16); while (true) { val n = z.read(b); if (n < 0) break; o.write(b, 0, n) } }
            }
        }
    }
}
