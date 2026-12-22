// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.mutableStateListOf
import io.github.soloincode.savekey.core.Kdbx
import java.io.File
import java.io.IOException
import java.util.Properties

/** A database the user opened before, and the key file to use with it, if remembered. */
data class DatabaseRef(
    val path: String,
    val keyFilePath: String? = null,
    /** When it was last unlocked (milliseconds since 1970). */
    val lastOpened: Long? = null,
    /** "Open read-only", remembered per database, as on iPhone and Android. */
    val opensReadOnly: Boolean = false,
    /** Quick unlock is on: the keyring keeps its master key (QuickUnlock). */
    val quickUnlock: Boolean = false,
) {
    val file: File get() = File(path)

    /** The name shown in lists: the file name without ".kdbx". */
    val displayName: String
        get() = file.name.removeSuffix(".kdbx").removeSuffix(".KDBX").ifEmpty { file.name }
}

/**
 * The list of databases on the start screen, newest first, as on Android. Databases stay where they
 * are: only their paths are kept, in databases.properties in [AppDirs.config].
 *
 * Each database's backup copy (the version before its last save, [DatabaseFile.backup]) goes when
 * the database leaves the list, as on iPhone: no hidden copy stays behind, one that could still open
 * with an old master password.
 */
class DatabaseStore(
    private val dir: File = AppDirs.config,
    private val backups: File = File(dir, "backups"),
) {
    private val file get() = File(dir, "databases.properties")

    /** Observed by the start screen. */
    val databases = mutableStateListOf<DatabaseRef>().apply { addAll(load()) }

    init {
        // Copies left by databases removed or moved before SaveKey deleted them (1.0.1 and earlier).
        runCatching { DatabaseFile.deleteOtherBackups(databases.map { it.file }, backups) }
    }

    fun find(path: String): DatabaseRef? = databases.firstOrNull { it.path == path }

    /** Adds a chosen file. Returns null when it is not a KeePass database (or can't be read). */
    fun add(file: File): DatabaseRef? {
        val head = try {
            file.inputStream().use { it.readNBytes(12) }
        } catch (_: IOException) {
            return null
        }
        if (!Kdbx.isKeePassFile(head)) return null
        val path = file.absoluteFile.normalize().path
        find(path)?.let { return it }
        val ref = DatabaseRef(path)
        databases.add(0, ref)
        persist()
        return ref
    }

    /** Takes [ref] off the list and deletes its backup copy. The database file itself stays. */
    fun remove(ref: DatabaseRef) {
        databases.removeAll { it.path == ref.path }
        persist()
        DatabaseFile.backupOf(ref.file, backups).delete()
    }

    /** Turns quick unlock off for [ref] (its key is gone or no longer works). */
    fun quickUnlockOff(ref: DatabaseRef): DatabaseRef {
        val updated = ref.copy(quickUnlock = false)
        val i = databases.indexOfFirst { it.path == ref.path }
        if (i >= 0) databases[i] = updated
        persist()
        return updated
    }

    /** After a successful unlock: remembers the key file (or none) and moves the database to the top. */
    fun unlocked(
        ref: DatabaseRef,
        keyFilePath: String?,
        now: Long = System.currentTimeMillis(),
        readOnly: Boolean = ref.opensReadOnly,
        quickUnlock: Boolean = ref.quickUnlock,
    ): DatabaseRef {
        val updated = ref.copy(keyFilePath = keyFilePath, lastOpened = now, opensReadOnly = readOnly, quickUnlock = quickUnlock)
        databases.removeAll { it.path == ref.path }
        databases.add(0, updated)
        persist()
        return updated
    }

    private fun load(): List<DatabaseRef> {
        if (!file.isFile) return emptyList()
        val p = Properties()
        try {
            file.reader(Charsets.UTF_8).use { p.load(it) }
        } catch (_: IOException) {
            return emptyList()
        }
        val count = p.getProperty("count")?.toIntOrNull() ?: 0
        return (0 until count).mapNotNull { i ->
            val path = p.getProperty("$i.path") ?: return@mapNotNull null
            DatabaseRef(path, p.getProperty("$i.keyFile"), p.getProperty("$i.lastOpened")?.toLongOrNull(),
                p.getProperty("$i.readOnly")?.toBooleanStrictOrNull() ?: false,
                p.getProperty("$i.quickUnlock")?.toBooleanStrictOrNull() ?: false)
        }
    }

    private fun persist() {
        val p = Properties()
        p.setProperty("count", databases.size.toString())
        databases.forEachIndexed { i, ref ->
            p.setProperty("$i.path", ref.path)
            ref.keyFilePath?.let { p.setProperty("$i.keyFile", it) }
            ref.lastOpened?.let { p.setProperty("$i.lastOpened", it.toString()) }
            if (ref.opensReadOnly) p.setProperty("$i.readOnly", "true")
            if (ref.quickUnlock) p.setProperty("$i.quickUnlock", "true")
        }
        dir.mkdirs()
        val tmp = File(dir, "databases.properties.tmp")
        tmp.writer(Charsets.UTF_8).use { p.store(it, "SaveKey: databases on the start screen") }
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
