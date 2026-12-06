package com.felix.faze

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import java.io.File

/** The picture shown next to the person's name. Purely for looks: it is kept on the phone, square and small, and never sent anywhere. */
object ProfilePhoto {
    const val SIZE = 256

    fun file(c: Context) = File(c.filesDir, "profile.png")

    /** Left, top and side of the biggest centred square in a w by h picture. */
    fun cropSquare(w: Int, h: Int): IntArray { val side = minOf(w, h); return intArrayOf((w - side) / 2, (h - side) / 2, side) }

    /** The power-of-two shrink factor that keeps the picture at least [target] pixels on its short side. */
    fun sampleSize(w: Int, h: Int, target: Int = SIZE * 2): Int { var s = 1; val short = minOf(w, h); while (short / (s * 2) >= target) s *= 2; return s }

    fun save(c: Context, uri: Uri): Boolean = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) false else {
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
            val src = c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (src == null) false else {
                val (x, y, side) = cropSquare(src.width, src.height).let { Triple(it[0], it[1], it[2]) }
                val out = Bitmap.createScaledBitmap(Bitmap.createBitmap(src, x, y, side, side), SIZE, SIZE, true)
                file(c).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                true
            }
        }
    } catch (e: Exception) { false }

    fun clear(c: Context) { file(c).delete() }
}

/** The round profile picture, or the first letter of the name on the accent colour when there is none. */
@Composable
fun Avatar(core: FazeCore, size: Dp, letterSize: TextUnit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val rev = core.profileRev
    val bmp = remember(rev) { try { ProfilePhoto.file(context).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } } catch (e: Exception) { null } }
    val name = core.settings.user.ifEmpty { "You" }
    if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = name, contentScale = ContentScale.Crop, modifier = modifier.size(size).clip(CircleShape))
    else Box(modifier = modifier.size(size).clip(CircleShape).background(accentGradient()), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = Palette.AccentInk, fontWeight = FontWeight.Bold, fontSize = letterSize)
    }
}
