package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.util.UUID

/** Copies and validates picker content before saving a new private WebP. Call on an IO dispatcher. */
internal object CustomBoardImageImporter {
    fun copyToPrivateWebp(context: Context, uri: Uri, directory: File): String {
        check(directory.exists() || directory.mkdirs()) { "Cannot create image directory" }
        val temp = File.createTempFile("import_", ".tmp", directory)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open image")
            input.use { source -> temp.outputStream().use { dest ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= 20L * 1024 * 1024) { "Image exceeds 20 MB" }
                    dest.write(buffer, 0, read)
                }
            } }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.path, bounds)
            require(bounds.outMimeType in setOf("image/png", "image/webp", "image/jpeg")) { "Select a PNG, JPEG or WebP image" }
            require(bounds.outWidth in 1..16384 && bounds.outHeight in 1..16384) { "Invalid image dimensions" }
            var sample = 1
            while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 2048) sample *= 2
            val decoded = BitmapFactory.decodeFile(temp.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: error("Could not decode image")
            val target = File(directory, "board_${UUID.randomUUID()}.webp")
            var oriented: Bitmap? = null
            try {
                // EXIF orientation is not JPEG-exclusive: WebP and PNG can carry it too
                // (e.g. iOS photo exports). Unsupported/absent EXIF simply yields
                // ORIENTATION_NORMAL, and a parser failure falls back to no rotation.
                val orientation = runCatching {
                    ExifInterface(temp.path).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
                val matrix = Matrix()
                when (orientation) {
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
                    ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
                    ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
                }
                if (!matrix.isIdentity) oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                target.outputStream().use { output ->
                    @Suppress("DEPRECATION")
                    val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP
                    check((oriented ?: decoded).compress(format, 100, output)) { "Could not save image" }
                }
            } catch (e: Exception) {
                target.delete()
                throw e
            } finally {
                if (oriented !== decoded) oriented?.recycle()
                decoded.recycle()
            }
            return target.name
        } finally {
            temp.delete()
        }
    }
}
