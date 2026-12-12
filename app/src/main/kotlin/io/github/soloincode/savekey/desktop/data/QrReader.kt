// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Reads the QR code in a picture (a screenshot of a one-time-password setup page, say). */
object QrReader {
    /** The text of the QR code in [file], or null if it isn't a picture or holds none. */
    fun read(file: File): String? = try {
        ImageIO.read(file)?.let(::read)
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun read(image: BufferedImage): String? {
        // Large screenshots are scaled down first, as on Android: QR codes don't need the detail.
        var picture = image
        while (maxOf(picture.width, picture.height) > 2400) picture = half(picture)
        val pixels = picture.getRGB(0, 0, picture.width, picture.height, null, 0, picture.width)
        val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true)
        return try {
            MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(picture.width, picture.height, pixels))), hints).text
        } catch (_: Exception) {
            null
        }
    }

    private fun half(image: BufferedImage): BufferedImage {
        val out = BufferedImage(image.width / 2, image.height / 2, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.drawImage(image, 0, 0, out.width, out.height, null)
        g.dispose()
        return out
    }
}
