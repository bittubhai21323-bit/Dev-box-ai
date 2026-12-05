package com.example.devboxai.files

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

class FileManager(private val context: Context) {
    fun fromTree(treeUri: Uri): DocumentFile? = DocumentFile.fromTreeUri(context, treeUri)
    fun list(dir: DocumentFile): List<DocumentFile> =
        dir.listFiles().sortedWith(compareBy({ !it.isDirectory }, { it.name ?: "" }))
    fun createFile(dir: DocumentFile, name: String): DocumentFile? =
        dir.createFile("application/octet-stream", name)
    fun createDir(dir: DocumentFile, name: String): DocumentFile? = dir.createDirectory(name)
    fun delete(file: DocumentFile): Boolean = file.delete()
    fun rename(file: DocumentFile, newName: String): Boolean = file.renameTo(newName)
    fun readText(file: DocumentFile): String = try {
        // Poori file memory me mat laao — badi file par OOM hota tha.
        // Editor ke liye pehle 2 MB kaafi hain, aage ka kata hua dikhega.
        val maxBytes = 2 * 1024 * 1024
        context.contentResolver.openInputStream(file.uri)?.use { input ->
            val buf = ByteArray(maxBytes)
            var total = 0
            while (total < maxBytes) {
                val n = input.read(buf, total, maxBytes - total)
                if (n == -1) break
                total += n
            }
            val text = String(buf, 0, total, Charsets.UTF_8)
            if (total == maxBytes && input.read() != -1) text + "\n\n… (file badi hai, aage ka hissa nahi dikhaya)" else text
        } ?: ""
    } catch (_: Exception) { "" }
}
