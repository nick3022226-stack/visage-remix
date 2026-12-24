package com.nixpix.visage.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Decodes photos safely, downscales them for the tiny vision model, and converts to RGB. */
object ImageUtils {

    data class PreparedImage(
        val rgb: ByteArray,
        val width: Int,
        val height: Int,
        val thumbPath: String?
    )

    private const val MAX_SIDE = 512

    fun prepareFromUri(context: Context, uri: Uri): PreparedImage? = try {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        prepareFromSource(context, source)
    } catch (_: Throwable) {
        null
    }

    fun prepareFromFile(context: Context, file: File): PreparedImage? = try {
        if (!file.exists() || file.length() == 0L) null
        else prepareFromSource(context, ImageDecoder.createSource(file))
    } catch (_: Throwable) {
        null
    }

    private fun prepareFromSource(context: Context, source: ImageDecoder.Source): PreparedImage? {
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val w = info.size.width
            val h = info.size.height
            val longest = max(w, h)
            if (longest > MAX_SIDE) {
                val scale = MAX_SIDE.toFloat() / longest
                decoder.setTargetSize(
                    max(1, (w * scale).roundToInt()),
                    max(1, (h * scale).roundToInt())
                )
            }
        }
        val bitmap = if (max(decoded.width, decoded.height) > MAX_SIDE) {
            val scale = MAX_SIDE.toFloat() / max(decoded.width, decoded.height)
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                max(1, (decoded.width * scale).roundToInt()),
                max(1, (decoded.height * scale).roundToInt()),
                true
            )
            if (scaled !== decoded) decoded.recycle()
            scaled
        } else decoded

        try {
            val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
            }
            val w = argb.width
            val h = argb.height
            if (w <= 0 || h <= 0) return null
            val pixels = IntArray(w * h)
            argb.getPixels(pixels, 0, w, 0, 0, w, h)
            val rgb = ByteArray(w * h * 3)
            var j = 0
            for (p in pixels) {
                rgb[j++] = ((p shr 16) and 0xFF).toByte()
                rgb[j++] = ((p shr 8) and 0xFF).toByte()
                rgb[j++] = (p and 0xFF).toByte()
            }
            val thumb = saveThumbnail(context, argb)
            if (argb !== bitmap) argb.recycle()
            return PreparedImage(rgb, w, h, thumb)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun saveThumbnail(context: Context, bitmap: Bitmap): String? {
        return try {
            val dir = File(context.cacheDir, "chat_images").apply { mkdirs() }
            // Keep only a handful of recent thumbnails so cache never grows unbounded.
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(11)?.forEach { it.delete() }
            val file = File(dir, "img_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            file.absolutePath
        } catch (_: Throwable) {
            null
        }
    }
}
