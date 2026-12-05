package com.bocchi.player.ui.graphics

import androidx.compose.ui.graphics.ImageBitmap
import coil3.Image
import coil3.request.ImageRequest
import coil3.transform.Transformation

/**
 * Pixel access to artwork, for the backdrops and palettes that read covers back
 * colour by colour. Compose reads pixels on every platform
 * ([ImageBitmap.readPixels]); what differs is getting a decoded Coil image into
 * an [ImageBitmap] and building one back out of pixels.
 */

/** Asks Coil for a bitmap the CPU can read — a software bitmap on Android. */
expect fun ImageRequest.Builder.forPixelAccess(): ImageRequest.Builder

/** The decoded image as a Compose bitmap. */
expect fun Image.toImageBitmap(): ImageBitmap

/** An ARGB_8888 bitmap of [width] x [height] from packed ARGB [pixels]. */
expect fun imageBitmapOf(pixels: IntArray, width: Int, height: Int): ImageBitmap

/** Every pixel of [image], packed ARGB, row by row. */
fun ImageBitmap.argbPixels(): IntArray =
    IntArray(width * height).also { readPixels(it) }

/** One colour the palette found, and how much of the image it covers. */
class Swatch(val rgb: Int, val population: Int)

/**
 * The colours androidx Palette would find in [image]: up to [maxColors]
 * swatches, with its default filter (near-black, near-white, the red I-line)
 * unless [clearFilters].
 */
expect fun paletteSwatches(image: ImageBitmap, maxColors: Int, clearFilters: Boolean): List<Swatch>

/**
 * Trims the letterbox bars a video thumbnail carries inside its own frame.
 *
 * A square crop cannot remove them: they are part of the picture, so cropping
 * to fill a square keeps the bars and throws away the sides instead. This
 * measures them off the edges and cuts them away first. Null where the
 * platform does not trim, in which case callers draw the artwork as it comes.
 */
expect fun artworkBarTrim(): Transformation?
