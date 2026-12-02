package com.example.engine.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.engine.model.SongChart
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

class SongLibrary(private val context: Context) {
    private val root = File(context.filesDir, "songs").apply { mkdirs() }

    fun loadAll(): List<SongChart> =
        (root.listFiles() ?: emptyArray()).filter { it.isDirectory }.flatMap { loadFolder(it) }

    private fun loadFolder(dir: File): List<SongChart> =
        dir.walkTopDown().filter { it.isFile }.toList().flatMap { f ->
            val text by lazy { f.readText(Charsets.UTF_8).removePrefix("\uFEFF") }
            when (f.extension.lowercase()) {
                "osu" -> listOfNotNull(runCatching { OsuMania.parse(text, f) }.getOrNull())
                "sm" -> runCatching { SmImporter.parse(text, f) }.getOrDefault(emptyList())
                else -> emptyList()
            }
        }

    fun importUri(uri: Uri): Int {
        val name = displayName(uri)
        val ext = name.substringAfterLast('.', "").lowercase()
        val base = name.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9._-]"), "_").take(60).ifBlank { "song" }
        val dir = File(root, base)
        dir.deleteRecursively()
        dir.mkdirs()
        val input = context.contentResolver.openInputStream(uri) ?: return 0
        input.use { ins ->
            if (ext == "osz" || ext == "zip") unzip(ins, dir)
            else File(dir, name.replace('/', '_')).outputStream().use { ins.copyTo(it) }
        }
        val n = loadFolder(dir).size
        if (n == 0) dir.deleteRecursively()
        return n
    }

    private fun unzip(ins: InputStream, dest: File) {
        val destPath = dest.canonicalPath + File.separator
        ZipInputStream(ins).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                val out = File(dest, e.name)
                if (out.canonicalPath.startsWith(destPath)) {
                    if (e.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
                zip.closeEntry()
                e = zip.nextEntry
            }
        }
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) return c.getString(i)
        }
        return uri.lastPathSegment ?: "import"
    }
}
