// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.roundToInt

/** Photos of a card, kept in its entry as on iPhone and Android. */
object CardPhotos {
    /** The longest side of a kept photo, in pixels. */
    const val MAX_SIDE = 1400

    /**
     * A picture as a JPEG at most [MAX_SIDE] pixels on its longest side, turned upright (Skia
     * applies the photo's EXIF orientation when decoding). Null if it isn't a picture.
     */
    fun jpeg(bytes: ByteArray): ByteArray? = runCatching {
        if (bytes.isEmpty()) return null
        val image = Image.makeFromEncoded(bytes)
        val longest = maxOf(image.width, image.height)
        if (longest <= 0) return null
        val scale = if (longest > MAX_SIDE) MAX_SIDE.toFloat() / longest else 1f
        val w = (image.width * scale).roundToInt().coerceAtLeast(1)
        val h = (image.height * scale).roundToInt().coerceAtLeast(1)
        val surface = Surface.makeRasterN32Premul(w, h)
        surface.canvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()),
            FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
        surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 75)?.bytes
    }.getOrNull()
}
