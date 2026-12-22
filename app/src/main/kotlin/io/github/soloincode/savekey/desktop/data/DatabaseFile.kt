// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest

/** A database file's date and size: compared first, so its content is read only when they change. */
data class FileMeta(val modified: Long, val size: Long)

/** Reading and safely replacing database files. */
object DatabaseFile {
    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun meta(file: File): FileMeta? = if (file.isFile) FileMeta(file.lastModified(), file.length()) else null

    /** True if SaveKey can replace the file: the file and its folder are writable. */
    fun isWritable(file: File): Boolean = file.canWrite() && (file.absoluteFile.parentFile?.canWrite() ?: false)

    /**
     * Replaces [file] with [data] in one step: written to a temporary file in the same folder,
     * flushed to disk, then renamed over it. A crash or power cut leaves either the old file or the
     * new one, never half of one. The file keeps its permissions (on Linux and macOS).
     */
    fun replace(file: File, data: ByteArray) {
        val dir = file.absoluteFile.parentFile
        val tmp = File.createTempFile(".${file.name}.", ".savekey-tmp", dir)
        try {
            // Permissions first, so the data is never in a file others can read.
            copyPermissions(file, tmp)
            FileOutputStream(tmp).use { out ->
                out.write(data)
                out.fd.sync()
            }
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            tmp.delete()
        }
    }

    /** The file keeps its permissions; a new file (a new database) is readable only by the user. */
    private fun copyPermissions(from: File, to: File) {
        val target = Files.getFileAttributeView(to.toPath(), PosixFileAttributeView::class.java) ?: return
        if (!from.exists()) {
            target.setPermissions(PosixFilePermissions.fromString("rw-------"))
            return
        }
        val source = Files.getFileAttributeView(from.toPath(), PosixFileAttributeView::class.java) ?: return
        target.setPermissions(source.readAttributes().permissions())
    }

    /**
     * Keeps the version before a save, still encrypted, in SaveKey's own folder (readable only by
     * the user): one per database.
     */
    fun backup(file: File, data: ByteArray, dir: File = File(AppDirs.config, "backups")) {
        privateFolder(dir)
        val target = backupOf(file, dir)
        val name = target.name
        // Created readable only by the user before anything is written to it.
        val tmp = if (posix(dir)) {
            Files.createTempFile(dir.toPath(), ".$name.", ".savekey-tmp", PosixFilePermissions.asFileAttribute(OWNER_ONLY)).toFile()
        } else {
            File.createTempFile(".$name.", ".savekey-tmp", dir)
        }
        try {
            FileOutputStream(tmp).use { out ->
                out.write(data)
                out.fd.sync()
            }
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    /** Where [file]'s backup copy is kept: named after the file's place, so each database has one. */
    fun backupOf(file: File, dir: File = File(AppDirs.config, "backups")): File =
        File(dir, sha256(file.absolutePath.toByteArray()).joinToString("") { "%02x".format(it) }.take(24) + ".kdbx")

    /** A backup copy's name, or one left half-written by [backup]. */
    private val BACKUP_NAME = Regex("[0-9a-f]{24}\\.kdbx|\\.[0-9a-f]{24}\\.kdbx\\..*\\.savekey-tmp")

    /**
     * Deletes the backup copies in [dir] that belong to none of [kept]: databases removed from the
     * list, or moved, before SaveKey deleted their copies. Only SaveKey's own copies are touched.
     */
    fun deleteOtherBackups(kept: Collection<File>, dir: File = File(AppDirs.config, "backups")) {
        val keep = kept.map { backupOf(it, dir).name }.toSet()
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name !in keep && BACKUP_NAME.matches(f.name)) f.delete()
        }
    }

    private val OWNER_ONLY = PosixFilePermissions.fromString("rw-------")

    private fun posix(dir: File) = Files.getFileAttributeView(dir.toPath(), PosixFileAttributeView::class.java) != null

    private fun privateFolder(dir: File) {
        dir.mkdirs()
        Files.getFileAttributeView(dir.toPath(), PosixFileAttributeView::class.java)
            ?.setPermissions(PosixFilePermissions.fromString("rwx------"))
    }
}
