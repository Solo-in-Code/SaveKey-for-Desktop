// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

class TemporaryFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val posix = "posix" in FileSystems.getDefault().supportedFileAttributeViews()

    @Before
    fun elsewhere() {
        TemporaryFiles.override = File(tmp.root, "attachments")
    }

    @After
    fun back() {
        TemporaryFiles.override = null
    }

    private fun mode(f: File) = PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath()))

    @Test
    fun writtenForThisUserOnly() {
        val file = TemporaryFiles.write("scan.pdf", byteArrayOf(1, 2, 3))
        assertEquals("scan.pdf", file.name)
        assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())
        if (posix) {
            assertEquals("rw-------", mode(file))
            assertEquals("rwx------", mode(file.parentFile))
            assertEquals("rwx------", mode(TemporaryFiles.folder))
        }
        val again = TemporaryFiles.write("scan.pdf", byteArrayOf(4))
        assertNotEquals("each in a folder of its own", file.parentFile, again.parentFile)
    }

    @Test
    fun clearedAtOnce() {
        TemporaryFiles.write("a.txt", byteArrayOf(1))
        TemporaryFiles.clear()
        assertFalse(TemporaryFiles.folder.exists())
    }

    @Test
    fun namesStayInTheirFolder() {
        assertEquals("_.._etc_passwd", TemporaryFiles.safeName("/../etc/passwd"))
        assertEquals("notes_ 1.txt", TemporaryFiles.safeName("notes: 1.txt"))
        assertEquals("hidden", TemporaryFiles.safeName(".hidden"))
        assertEquals("attachment", TemporaryFiles.safeName("..."))
    }
}
