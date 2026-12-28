package pl.przepisy.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min

/** Fixed 480 × 360 px JPEG, exactly 28 KiB, including a standard JPEG COM segment. */
internal object PhotoNormalizer {
    const val WIDTH = 480
    const val HEIGHT = 360
    const val BYTES = 28 * 1024

    fun alreadyNormalized(file: File): Boolean {
        if (!file.isFile || file.length() != BYTES.toLong()) return false
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, b)
        return b.outWidth == WIDTH && b.outHeight == HEIGHT && b.outMimeType == "image/jpeg"
    }

    fun normalize(input: File): ByteArray {
        if (alreadyNormalized(input)) return input.readBytes()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Nieprawidłowe zdjęcie." }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val decoded = BitmapFactory.decodeFile(input.path, BitmapFactory.Options().apply {
            inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: error("Nie można odczytać zdjęcia.")
        val orientation = runCatching { ExifInterface(input.path).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }.getOrDefault(1)
        val matrix = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(-90f); postScale(-1f, 1f) }
                8 -> setRotate(-90f)
            }
        }
        val upright = if (matrix.isIdentity) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        val canvasBitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            val scale = min(WIDTH.toFloat() / upright.width, HEIGHT.toFloat() / upright.height)
            val w = upright.width * scale
            val h = upright.height * scale
            val rect = RectF((WIDTH - w) / 2, (HEIGHT - h) / 2, (WIDTH + w) / 2, (HEIGHT + h) / 2)
            Canvas(canvasBitmap).apply {
                drawColor(Color.rgb(25, 25, 27))
                drawBitmap(upright, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            }
            // Prefer detail; if unusually noisy, reduce quality or downsample before restoring the fixed canvas.
            for (divisor in listOf(1, 2, 4)) {
                val small = if (divisor == 1) canvasBitmap else Bitmap.createScaledBitmap(canvasBitmap, WIDTH/divisor, HEIGHT/divisor, true)
                val candidate = if (divisor == 1) small else Bitmap.createScaledBitmap(small, WIDTH, HEIGHT, true)
                try {
                    for (quality in 86 downTo 6 step 5) {
                        val jpeg = ByteArrayOutputStream().use { out ->
                            check(candidate.compress(Bitmap.CompressFormat.JPEG, quality, out))
                            out.toByteArray()
                        }
                        if (jpeg.size <= BYTES - 4) return padJpeg(jpeg)
                    }
                } finally {
                    if (candidate !== canvasBitmap) candidate.recycle()
                    if (small !== canvasBitmap && small !== candidate) small.recycle()
                }
            }
            error("Nie udało się zmniejszyć zdjęcia.")
        } finally {
            canvasBitmap.recycle()
            if (upright !== decoded) upright.recycle()
            decoded.recycle()
        }
    }

    private fun padJpeg(jpeg: ByteArray): ByteArray {
        check((jpeg[jpeg.lastIndex - 1].toInt() and 255) == 255 && (jpeg.last().toInt() and 255) == 217)
        val extra = BYTES - jpeg.size
        check(extra in 4..65537)
        // Insert a valid, harmless JPEG comment segment immediately before the EOI marker.
        return ByteArray(BYTES).also { result ->
            val end = jpeg.size - 2
            jpeg.copyInto(result, endIndex = end)
            result[end] = 0xff.toByte()
            result[end + 1] = 0xfe.toByte()
            val len = extra - 2
            result[end + 2] = (len shr 8).toByte()
            result[end + 3] = len.toByte()
            result[BYTES - 2] = 0xff.toByte()
            result[BYTES - 1] = 0xd9.toByte()
        }
    }
}
