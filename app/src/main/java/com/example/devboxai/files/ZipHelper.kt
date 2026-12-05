package com.example.devboxai.files

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ZipHelper {

    // Zip bomb guard: isse zyada entries / bytes aaye to aage extract band
    private const val MAX_ENTRIES = 5000
    private const val MAX_TOTAL_BYTES = 200L * 1024 * 1024

    fun zip(context: Context, sourceDir: DocumentFile, dest: DocumentFile) {
        context.contentResolver.openOutputStream(dest.uri)?.use { out ->
            ZipOutputStream(BufferedOutputStream(out)).use { zip ->
                addTree(context, sourceDir, "", zip)
            }
        }
    }

    private fun addTree(ctx: Context, dir: DocumentFile, base: String, zip: ZipOutputStream) {
        dir.listFiles().forEach { f ->
            val name = f.name ?: return@forEach
            val path = "$base$name"
            if (f.isDirectory) {
                zip.putNextEntry(ZipEntry("$path/")); zip.closeEntry()
                addTree(ctx, f, "$path/", zip)
            } else {
                zip.putNextEntry(ZipEntry(path))
                ctx.contentResolver.openInputStream(f.uri)?.use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun unzip(context: Context, zipFile: DocumentFile, destDir: DocumentFile) {
        context.contentResolver.openInputStream(zipFile.uri)?.use { input ->
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                var count = 0
                var totalBytes = 0L
                while (entry != null) {
                    if (++count > MAX_ENTRIES || totalBytes > MAX_TOTAL_BYTES) break
                    // Zip Slip guard: ".." / "." wale path kabhi destDir se bahar na jayein.
                    // Backslash ko bhi separator maano (Windows wale zip).
                    val parts = entry.name.replace('\\', '/').split('/')
                        .filter { it.isNotEmpty() && it != ".." && it != "." }
                    if (parts.isEmpty()) { zip.closeEntry(); entry = zip.nextEntry; continue }
                    var current = destDir
                    var skip = false
                    for (i in parts.indices) {
                        val isLast = i == parts.lastIndex
                        val existing = current.findFile(parts[i])
                        current = when {
                            existing != null -> existing
                            isLast && !entry.isDirectory ->
                                current.createFile("application/octet-stream", parts[i])
                                    ?: run { skip = true; current }
                            else -> current.createDirectory(parts[i])
                                ?: run { skip = true; current }
                        }
                        if (skip) break
                    }
                    // File ki jagah directory mili (ya create fail) to us
                    // entry ko chhodo — directory par likhne ki koshish mat karo
                    if (!skip && !entry.isDirectory && current.isFile) {
                        context.contentResolver.openOutputStream(current.uri)?.use { out ->
                            val buf = ByteArray(16384)
                            while (true) {
                                val n = zip.read(buf)
                                if (n == -1) break
                                totalBytes += n
                                if (totalBytes > MAX_TOTAL_BYTES) break
                                out.write(buf, 0, n)
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
    }
}
