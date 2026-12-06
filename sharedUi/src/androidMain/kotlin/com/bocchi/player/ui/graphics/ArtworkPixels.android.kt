package com.bocchi.player.ui.graphics

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.palette.graphics.Palette
import coil3.Image
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import coil3.transform.Transformation

actual fun ImageRequest.Builder.forPixelAccess(): ImageRequest.Builder = allowHardware(false)

actual fun Image.toImageBitmap(): ImageBitmap = toBitmap().asImageBitmap()

actual fun imageBitmapOf(pixels: IntArray, width: Int, height: Int): ImageBitmap =
    Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()

actual fun paletteSwatches(image: ImageBitmap, maxColors: Int, clearFilters: Boolean): List<Swatch> {
    val builder = Palette.from(image.asAndroidBitmap()).maximumColorCount(maxColors)
    if (clearFilters) builder.clearFilters()
    return builder.generate().swatches.map { Swatch(it.rgb, it.population) }
}

actual fun artworkBarTrim(): Transformation? = TrimBlackBarsTransformation

/**
 * Cuts the black bars a video thumbnail has baked into its frame.
 *
 * Walks in from each edge while the whole row (or column) is near-black, and
 * crops the picture to what is left. Bounded twice over, so ordinary artwork is
 * never touched: an edge only counts as a bar when 98% of it is black, and no
 * side gives up more than [MAX_TRIM] of the image, which leaves a cover with a
 * genuinely black corner in place.
 */
private object TrimBlackBarsTransformation : Transformation() {

    override val cacheKey = "bocchi-trim-black-bars-v1"

    /** Brightest channel value still counted as black (0..255). */
    private const val BLACK = 24

    /** Share of a row or column that must be black before it counts as a bar. */
    private const val SOLID = 0.98f

    /** Most of the image any one side may lose. */
    private const val MAX_TRIM = 0.2f

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        if (width < 4 || height < 4) return input

        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)

        fun black(pixel: Int): Boolean {
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            return r <= BLACK && g <= BLACK && b <= BLACK
        }

        fun rowIsBar(y: Int): Boolean {
            var count = 0
            val row = y * width
            for (x in 0 until width) if (black(pixels[row + x])) count++
            return count >= (width * SOLID).toInt()
        }

        fun columnIsBar(x: Int): Boolean {
            var count = 0
            for (y in 0 until height) if (black(pixels[y * width + x])) count++
            return count >= (height * SOLID).toInt()
        }

        val maxRows = (height * MAX_TRIM).toInt()
        val maxColumns = (width * MAX_TRIM).toInt()

        var top = 0
        while (top < maxRows && rowIsBar(top)) top++
        var bottom = height - 1
        while (bottom > height - 1 - maxRows && bottom >= top && rowIsBar(bottom)) bottom--
        var left = 0
        while (left < maxColumns && columnIsBar(left)) left++
        var right = width - 1
        while (right > width - 1 - maxColumns && right >= left && columnIsBar(right)) right--

        val cropWidth = right - left + 1
        val cropHeight = bottom - top + 1
        if (cropWidth < 8 || cropHeight < 8) return input
        if (left == 0 && top == 0 && cropWidth == width && cropHeight == height) return input

        return Bitmap.createBitmap(input, left, top, cropWidth, cropHeight)
    }
}
