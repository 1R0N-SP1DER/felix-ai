package com.felix.faze

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import java.io.File

/** The person's own font file (.ttf, .otf or a .ttc collection), copied into the app so it keeps working when the original moves. */
object FontStore {
    const val MAX_BYTES = 20L * 1024 * 1024

    /** True when the first bytes are those of a TrueType, OpenType or font collection file. */
    fun looksLikeFont(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val tag = String(head, 0, 4, Charsets.ISO_8859_1)
        return tag == "OTTO" || tag == "true" || tag == "ttcf" || (head[0] == 0.toByte() && head[1] == 1.toByte() && head[2] == 0.toByte() && head[3] == 0.toByte())
    }

    fun file(context: Context): File = File(File(context.filesDir, "fonts").also { it.mkdirs() }, "custom.ttf")

    /** Copies the chosen file in when it is a font. Returns the file's name to show, or null when it is not a usable font. */
    fun import(context: Context, uri: Uri): String? {
        return try {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "custom font"
            val tmp = File(file(context).parentFile, "incoming.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) { tmp.delete(); return null }
                        out.write(buf, 0, n)
                    }
                }
            } ?: return null
            val head = ByteArray(4)
            tmp.inputStream().use { it.read(head) }
            val loads = looksLikeFont(head) && try { android.graphics.Typeface.createFromFile(tmp); true } catch (e: Exception) { false }
            if (!loads) { tmp.delete(); return null }
            file(context).delete()
            if (!tmp.renameTo(file(context))) { tmp.delete(); return null }
            name
        } catch (e: Exception) {
            null
        }
    }

    /** The custom font as a family, or null when none was added. [version] changes when a new file replaces it. */
    @Suppress("UNUSED_PARAMETER")
    fun family(context: Context, version: Int): FontFamily? {
        val f = file(context)
        return if (f.isFile) try { FontFamily(Font(f)) } catch (e: Exception) { null } else null
    }
}
