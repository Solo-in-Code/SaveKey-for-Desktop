// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.IconImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

class IconImageTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun picture(w: Int, h: Int, format: String) =
        tmp.newFile("p$w.$format").also { ImageIO.write(BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), format, it) }

    private fun size(png: ByteArray) = ImageIO.read(ByteArrayInputStream(png)).let { it.width to it.height }

    @Test
    fun aPhotoBecomesASmallPng() {
        val png = IconImage.fromPicture(picture(1600, 1200, "jpg"))!!
        assertEquals(128 to 96, size(png))
        assertEquals("PNG", String(png, 1, 3))
    }

    @Test
    fun aSmallPictureKeepsItsSize() {
        assertEquals(32 to 32, size(IconImage.fromPicture(picture(32, 32, "png"))!!))
    }

    @Test
    fun notAPicture() {
        assertNull(IconImage.fromPicture(tmp.newFile("notes.txt").apply { writeText("hello") }))
    }
}
