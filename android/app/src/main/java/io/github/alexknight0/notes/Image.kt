package io.github.alexknight0.notes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

const val IMAGE_MAX_SIDE = 1024
const val IMAGE_MAX_CHARS = 150_000 // data URL length of one photo (same limit as the website)
const val MAX_IMAGES = 5

/** Downscale to <= 1024 px and JPEG-compress into a data URL <= ~150 KB, like compressImage() in app.js. */
fun compressImage(context: Context, uri: Uri): String? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= IMAGE_MAX_SIDE) sample *= 2
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    // Photos from the camera app are often stored rotated; apply EXIF orientation.
    val bitmap = rotated(context, uri, decoded)
    var side = IMAGE_MAX_SIDE
    while (true) {
        val scale = minOf(1f, side.toFloat() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
        for (quality in listOf(80, 65, 50)) {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val url = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (url.length <= IMAGE_MAX_CHARS) return url
        }
        side = (side * 0.75).toInt()
        if (side < 64) return null
    }
}

private fun rotated(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            androidx.exifinterface.media.ExifInterface(it).getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1)
        }
    }.getOrNull() ?: 1
    val degrees = when (orientation) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
    if (degrees == 0f) return bitmap
    val m = android.graphics.Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
}

/** Decode a stored data URL for display (thumbnails are at most 1024 px already). */
fun decodeDataUrl(url: String): Bitmap? = runCatching {
    val bytes = Base64.decode(url.substringAfter(','), Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}.getOrNull()
