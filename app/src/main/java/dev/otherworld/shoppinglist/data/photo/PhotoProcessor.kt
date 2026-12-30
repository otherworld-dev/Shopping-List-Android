package dev.otherworld.shoppinglist.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.otherworld.shoppinglist.domain.scan.ColumnShape
import dev.otherworld.shoppinglist.domain.scan.Cut
import dev.otherworld.shoppinglist.domain.scan.CutPoint
import dev.otherworld.shoppinglist.domain.scan.PAGE_FINDER_EDGE
import dev.otherworld.shoppinglist.domain.scan.Page
import dev.otherworld.shoppinglist.domain.scan.PhotoLayout
import dev.otherworld.shoppinglist.domain.scan.columnShapes
import dev.otherworld.shoppinglist.domain.scan.findPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.hypot

/** The picked file could not be read as a picture. */
class PhotoDecodeException(cause: Throwable? = null) : IOException("Could not decode image", cause)

/** Even shrunk, the photo is more than the server takes. */
class PhotoTooLargeException : IOException("Image is too large")

/**
 * Turns a picked or taken picture into the JPEG that's uploaded: upright, shrunk to
 * [PHOTO_MAX_EDGE] and re-encoded. Always re-encoded, unlike the web app (which sends the
 * original when that's smaller), so a HEIC photo, which the server refuses, goes up as JPEG
 * and its location never leaves the phone.
 */
@Singleton
class PhotoProcessor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cameraDir get() = File(context.cacheDir, CAMERA_DIR).apply { mkdirs() }

    suspend fun prepare(source: Uri): ByteArray = withContext(Dispatchers.IO) {
        val bitmap = decode(source, PHOTO_MAX_EDGE)
        try {
            bitmap.toJpeg()
        } finally {
            bitmap.recycle()
        }
    }

    /** Where the page seems to be in the picture at [source], or null when that's not clear. */
    suspend fun findPage(source: Uri): Page? = withContext(Dispatchers.IO) {
        val bitmap = decode(source, PAGE_FINDER_EDGE)
        try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            findPage(pixels, bitmap.width, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * The columns [layout] has in the picture at [source], left to right, with the page
     * straightened and each shrunk so its longest edge fits [maxEdge].
     */
    suspend fun prepareColumns(source: Uri, layout: PhotoLayout, maxEdge: Int): List<ByteArray> = withContext(Dispatchers.IO) {
        // A column is a part of the photo, so it's cut from a larger copy to come out as sharp.
        val whole = layout == PhotoLayout()
        val bitmap = decode(source, if (whole) maxEdge else maxEdge * 2)
        try {
            if (whole) {
                listOf(bitmap.toJpeg())
            } else {
                val page = StraightPage(bitmap, layout.page)
                columnShapes(layout.cuts.map(page::straighten)).map { shape ->
                    val column = bitmap.column(shape, page, maxEdge)
                    try {
                        column.toJpeg()
                    } finally {
                        column.recycle()
                    }
                }
            }
        } catch (e: OutOfMemoryError) {
            throw PhotoDecodeException(e)
        } finally {
            bitmap.recycle()
        }
    }

    /** A picture of just the [page] in the one at [source], straightened, to check what was read against. [discard] it after. */
    suspend fun savePage(source: Uri, page: Page): Uri = withContext(Dispatchers.IO) {
        val bitmap = decode(source, PAGE_PREVIEW_EDGE)
        val jpeg = try {
            val column = bitmap.column(columnShapes(emptyList()).single(), StraightPage(bitmap, page), PAGE_PREVIEW_EDGE)
            try {
                column.toJpeg()
            } finally {
                column.recycle()
            }
        } catch (e: OutOfMemoryError) {
            throw PhotoDecodeException(e)
        } finally {
            bitmap.recycle()
        }
        val file = File(cameraDir, "page-${System.currentTimeMillis()}.jpg")
        file.writeBytes(jpeg)
        FileProvider.getUriForFile(context, authority, file)
    }

    /** Where [page] is on [photo], and how it goes to a rectangle of [width] by [height], as if seen from right above. */
    private class StraightPage(photo: Bitmap, page: Page) {
        private val corners = page.corners.map { it.across * photo.width to it.down * photo.height }
        private val photoWidth = photo.width
        private val photoHeight = photo.height
        val width = maxOf(1f, length(0, 1), length(3, 2))
        val height = maxOf(1f, length(0, 3), length(1, 2))
        val matrix = Matrix().apply {
            val from = corners.flatMap { (x, y) -> listOf(x, y) }.toFloatArray()
            setPolyToPoly(from, 0, floatArrayOf(0f, 0f, width, 0f, width, height, 0f, height), 0, 4)
        }

        private fun length(from: Int, to: Int) =
            hypot(corners[to].first - corners[from].first, corners[to].second - corners[from].second)

        /** [cut], given as shares of the photo, as shares of the page. */
        fun straighten(cut: Cut): Cut {
            val points = cut.points.flatMap { listOf(it.across * photoWidth, it.down * photoHeight) }.toFloatArray()
            matrix.mapPoints(points)
            return Cut(points.toList().chunked(2) { (x, y) -> CutPoint(x / width, y / height) })
        }
    }

    /** What's inside [shape], with the rest of the rectangle it takes up painted over like the paper. */
    private fun Bitmap.column(shape: ColumnShape, page: StraightPage, maxEdge: Int): Bitmap {
        val left = shape.from * page.width
        val across = maxOf(1f, shape.to * page.width - left)
        val (w, h) = shrunkSize(ceil(across).toInt(), ceil(page.height).toInt(), maxEdge)
        val inside = Path().apply {
            // Down the left side and back up the right.
            (shape.left.points + shape.right.points.reversed()).forEachIndexed { i, point ->
                val x = (point.across * page.width - left) * w / across
                val y = point.down * h
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        val onto = Matrix(page.matrix).apply {
            postTranslate(-left, 0f)
            postScale(w / across, h / page.height)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { column ->
            val canvas = Canvas(column)
            canvas.drawColor(paperColour(shape, page))
            canvas.clipPath(inside)
            canvas.drawBitmap(this, onto, Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    /** The usual colour just inside [shape]'s cuts: a plain white edge could be read as a stroke. */
    private fun Bitmap.paperColour(shape: ColumnShape, page: StraightPage): Int {
        val places = (0 until PAPER_SAMPLES).flatMap { i ->
            val down = (i + 0.5f) / PAPER_SAMPLES
            // The sides of the page aren't cuts, and may be just off the paper.
            listOfNotNull(
                (shape.left.at(down) + PAPER_INSET).takeIf { shape.from > 0f },
                (shape.right.at(down) - PAPER_INSET).takeIf { shape.to < 1f },
            ).flatMap { listOf(it * page.width, down * page.height) }
        }.toFloatArray()
        val back = Matrix()
        // Without a cut there's nothing to paint over.
        if (places.isEmpty() || !page.matrix.invert(back)) return Color.WHITE
        back.mapPoints(places)
        val pixels = places.toList().chunked(2) { (x, y) ->
            getPixel(x.toInt().coerceIn(0, width - 1), y.toInt().coerceIn(0, height - 1))
        }
        fun middle(part: (Int) -> Int) = pixels.map(part).sorted()[pixels.size / 2]
        return Color.rgb(middle(Color::red), middle(Color::green), middle(Color::blue))
    }

    private fun decode(source: Uri, maxEdge: Int): Bitmap = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeModern(source, maxEdge) else decodeLegacy(source, maxEdge)
    } catch (e: OutOfMemoryError) {
        throw PhotoDecodeException(e)
    } catch (e: Exception) {
        throw PhotoDecodeException(e)
    }

    private fun Bitmap.toJpeg(): ByteArray = ByteArrayOutputStream().use { out ->
        if (!compress(Bitmap.CompressFormat.JPEG, PHOTO_JPEG_QUALITY, out)) throw PhotoDecodeException()
        out.toByteArray()
    }

    private val authority get() = "${context.packageName}.photos"

    /** A fresh file for the camera app to write into, shared through the FileProvider. */
    fun newCameraTarget(): Uri {
        // Any left behind by a process that died mid-upload.
        val stale = System.currentTimeMillis() - STALE_MS
        cameraDir.listFiles()?.filter { it.lastModified() < stale }?.forEach { it.delete() }
        val file = File(cameraDir, "photo-${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, authority, file)
    }

    /** Throws away a camera picture once uploaded or abandoned; a picked one isn't ours to touch. */
    fun discard(source: Uri) {
        if (source.authority != authority) return
        val name = source.lastPathSegment ?: return
        // The segment comes decoded, so an encoded "../" would climb out; only delete inside cache/photos.
        val dir = cameraDir.canonicalFile
        val file = File(dir, name).canonicalFile
        if (file.parentFile == dir) file.delete()
    }

    // ImageDecoder reads HEIC too, and applies the EXIF rotation itself.
    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeModern(source: Uri, maxEdge: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, source)) { decoder, info, _ ->
            val (w, h) = shrunkSize(info.size.width, info.size.height, maxEdge)
            decoder.setTargetSize(w, h)
            // A software bitmap, so it can be compressed.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    private fun decodeLegacy(source: Uri, maxEdge: Int): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: throw PhotoDecodeException()
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw PhotoDecodeException()
        val options = BitmapFactory.Options().apply { inSampleSize = decodeSampleSize(bounds.outWidth, bounds.outHeight, maxEdge) }
        val sampled = resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw PhotoDecodeException()
        val rotation = resolver.openInputStream(source)?.use { exifRotation(ExifInterface(it)) } ?: 0
        val (w, h) = shrunkSize(sampled.width, sampled.height, maxEdge)
        val matrix = Matrix().apply {
            postScale(w.toFloat() / sampled.width, h.toFloat() / sampled.height)
            postRotate(rotation.toFloat())
        }
        val result = Bitmap.createBitmap(sampled, 0, 0, sampled.width, sampled.height, matrix, true)
        if (result !== sampled) sampled.recycle()
        return result
    }

    private fun exifRotation(exif: ExifInterface): Int =
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    private companion object {
        const val CAMERA_DIR = "photos"
        const val PAGE_PREVIEW_EDGE = 2400
        const val PAPER_SAMPLES = 60
        const val PAPER_INSET = 0.01f
        const val STALE_MS = 60L * 60 * 1000
    }
}
