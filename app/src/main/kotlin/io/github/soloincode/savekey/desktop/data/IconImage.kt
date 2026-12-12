// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.roundToInt

/** A picture made into a custom icon, as on iPhone and Android: a PNG at most 128 px on its longest side. */
object IconImage {
    const val MAX = 128

    /** Null if [file] isn't a picture Java can read (PNG, JPEG, GIF, BMP…). */
    fun fromPicture(file: File): ByteArray? = try {
        ImageIO.read(file)?.let(::png)
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun png(image: BufferedImage): ByteArray {
        val scale = minOf(1.0, MAX.toDouble() / max(image.width, image.height))
        val w = max(1, (image.width * scale).roundToInt())
        val h = max(1, (image.height * scale).roundToInt())
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.drawImage(image, 0, 0, w, h, null)
        g.dispose()
        return ByteArrayOutputStream().use {
            ImageIO.write(out, "png", it)
            it.toByteArray()
        }
    }
}
