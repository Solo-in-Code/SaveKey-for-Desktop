// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import io.github.soloincode.savekey.desktop.data.QrReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

class QrReaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val link = "otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub"

    /** A screenshot-like picture: white, with the QR code somewhere in it. */
    private fun picture(width: Int, height: Int, text: String?): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, width, height)
        if (text != null) {
            val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)
            val scale = 8
            g.color = Color.BLACK
            for (y in 0 until m.height) for (x in 0 until m.width) {
                if (m[x, y]) g.fillRect(width / 3 + x * scale, height / 3 + y * scale, scale, scale)
            }
        }
        g.dispose()
        return image
    }

    @Test
    fun readsTheLinkFromAPicture() {
        val file = tmp.newFile("setup.png").also { ImageIO.write(picture(900, 700, link), "png", it) }
        assertEquals(link, QrReader.read(file))
    }

    @Test
    fun readsALargeScreenshot() {
        val file = tmp.newFile("screen.png").also { ImageIO.write(picture(5120, 2880, link), "png", it) }
        assertEquals(link, QrReader.read(file))
    }

    @Test
    fun nothingWithoutAQrCode() {
        val file = tmp.newFile("blank.png").also { ImageIO.write(picture(400, 300, null), "png", it) }
        assertNull(QrReader.read(file))
        assertNull(QrReader.read(tmp.newFile("notes.txt").apply { writeText("not a picture") }))
    }
}
