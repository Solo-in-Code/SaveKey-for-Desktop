// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID

/**
 * Attachments being opened in another app, as on Android: each is written to a folder only this
 * user can read, and the folder is emptied when the database locks, when SaveKey quits, and when
 * it starts (after a crash). On Linux it is in XDG_RUNTIME_DIR, which lives in memory.
 */
object TemporaryFiles {
    /** Tests point this elsewhere. */
    var override: File? = null

    val folder: File
        get() = override ?: run {
            val runtime = System.getenv("XDG_RUNTIME_DIR")?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isDirectory }
            if (runtime != null) {
                File(runtime, "savekey-attachments")
            } else {
                File(System.getProperty("java.io.tmpdir"), "savekey-attachments-" + System.getProperty("user.name").orEmpty())
            }
        }

    /** Writes [data] as [name] in a folder of its own, readable only by this user, and returns it. */
    fun write(name: String, data: ByteArray): File {
        val dir = File(private(folder), UUID.randomUUID().toString())
        private(dir)
        val file = File(dir, safeName(name))
        if (posix(dir)) {
            Files.createFile(file.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        }
        file.writeBytes(data)
        return file
    }

    fun clear() {
        folder.deleteRecursively()
    }

    /** A file name without folders or characters file systems refuse. */
    fun safeName(name: String): String =
        name.replace(Regex("[/\\\\:*?\"<>|\\u0000-\\u001f]"), "_").trimStart('.').ifBlank { "attachment" }.take(120)

    private fun posix(dir: File) = Files.getFileAttributeView(dir.toPath(), PosixFileAttributeView::class.java) != null

    private fun private(dir: File): File {
        dir.mkdirs()
        Files.getFileAttributeView(dir.toPath(), PosixFileAttributeView::class.java)
            ?.setPermissions(PosixFilePermissions.fromString("rwx------"))
        return dir
    }
}
