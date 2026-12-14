// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdbxException
import io.github.soloincode.savekey.core.adoptContent
import io.github.soloincode.savekey.core.contentFingerprint
import io.github.soloincode.savekey.core.merge
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.nio.file.Files
import kotlinx.coroutines.delay
import io.github.soloincode.savekey.core.SyncConflictCopies
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** What the last save did; the window shows a bar for [Failed] and [Conflict]. */
sealed interface SaveState {
    data object Idle : SaveState
    data object Saving : SaveState
    data class Failed(val error: SaveError) : SaveState

    /** The file was saved elsewhere with another master key: it can't be merged. Nothing was written. */
    data object Conflict : SaveState
}

sealed interface SaveError {
    data object Unreachable : SaveError
    data object NotVerified : SaveError
    data class Other(val message: String) : SaveError
}

/**
 * Saves the open database after every change and follows changes saved elsewhere, as SaveKey for
 * Android and iPhone do.
 *
 * - Saving: the file is read first. If another device or app changed it, that version is opened
 *   and merged in (as KeePassXC merges), then the result is written. A version with another
 *   master key can't be merged: nothing is written ([SaveState.Conflict]).
 * - Writing: the previous version is kept as a backup, the file is replaced in one step
 *   ([DatabaseFile.replace]), then read back: if it doesn't match, the previous version goes back.
 * - Following: while the database is open, [check] looks at the file every few seconds (date and
 *   size first) and merges changes from elsewhere in.
 *
 * Runs its bookkeeping on [scope]'s thread (the window's); reading and writing on [io].
 */
class DatabaseSaver(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val backups: File = File(AppDirs.config, "backups"),
) {
    var state by mutableStateOf<SaveState>(SaveState.Idle)
        private set

    /** Goes up each time changes saved elsewhere were merged in, for a short notice. */
    var mergedCount by mutableIntStateOf(0)
        private set

    private class Open(val file: File, val db: Database, val onChanged: () -> Unit) {
        var key: CompositeKey? = null

        /** The key the file on disk has (it differs from [key] after a master key change, until saved). */
        var fileKey: CompositeKey? = null
        var knownHash: ByteArray? = null
        var knownMeta: FileMeta? = null
        var writable = true
    }

    private var open: Open? = null

    // Conflict copies (the iPhone app's: rclone, Syncthing, Dropbox, Nextcloud, InLines)

    /** Conflict copies of the open database in its folder, newest first, not ignored. Empty when read-only. */
    var conflictCopies by mutableStateOf<List<ConflictCopy>>(emptyList())
        private set

    /** The copy being merged (its file name), or null. */
    var merging by mutableStateOf<String?>(null)
        private set

    /** What a merge ended with, for a note or a message; the UI clears it. */
    var mergeResult by mutableStateOf<MergeResult?>(null)

    private val ignoredCopies = mutableSetOf<String>()
    private var busy = false
    private var pending = false
    private var pendingForce = false

    /** After unlocking: [fileHash] is the hash of the file as read. [onChanged] redraws the screens. */
    fun start(file: File, db: Database, key: CompositeKey, fileHash: ByteArray, writable: Boolean, onChanged: () -> Unit) {
        open = Open(file, db, onChanged).apply {
            this.key = key
            fileKey = key
            knownHash = fileHash
            knownMeta = DatabaseFile.meta(file)
            this.writable = writable
        }
        state = SaveState.Idle
        pending = false
        pendingForce = false
        resetCopies()
    }

    private fun resetCopies() {
        conflictCopies = emptyList()
        ignoredCopies.clear()
        merging = null
        mergeResult = null
    }

    /** After locking. A save already writing finishes; nothing new starts. */
    fun stop() {
        resetCopies()
        open = null
        state = SaveState.Idle
        pending = false
        pendingForce = false
    }

    /** True while saving or checking. */
    val isBusy: Boolean get() = busy

    // Saving

    /** Saves now, or right after the work in progress. [force] writes even over a version that can't be merged. */
    fun save(force: Boolean = false) {
        if (open == null) return
        if (busy) {
            pending = true
            pendingForce = pendingForce || force
            return
        }
        busy = true
        scope.launch {
            try {
                runSaves(force)
            } finally {
                busy = false
            }
        }
    }

    /** Saves until nothing is left to save. True when the file now holds this database. */
    private suspend fun runSaves(force: Boolean): Boolean {
        var f = force
        var attempts = 0
        while (true) {
            pending = false
            val result = saveOnce(f)
            f = pendingForce
            pendingForce = false
            // The file changed again between reading and writing: go round once more.
            if (result == Result.AGAIN && attempts++ < 3) continue
            if (result != Result.DONE || !pending) return result == Result.DONE && state == SaveState.Idle
        }
    }

    private enum class Result { DONE, AGAIN, STOPPED }

    private suspend fun saveOnce(force: Boolean): Result {
        val o = open ?: return Result.STOPPED
        val key = o.key ?: return Result.STOPPED
        state = SaveState.Saving
        var expected = o.knownHash
        var merged = false
        if (!force) {
            when (val look = withContext(io) { look(o.file, expected, o.fileKey ?: key) }) {
                is Look.Unchanged -> {}
                is Look.Changed -> {
                    if (open !== o) return Result.STOPPED
                    val summary = o.db.merge(look.database, preferOtherSettingsOnTie = true)
                    merged = summary.itemChanges > 0 || summary.metadataChanged
                    expected = look.hash
                    o.onChanged()
                }
                Look.OtherKey -> {
                    if (open === o) state = SaveState.Conflict
                    return Result.STOPPED
                }
                is Look.Failed -> {
                    if (open === o) state = SaveState.Failed(look.error)
                    return Result.STOPPED
                }
            }
        }
        if (open !== o) return Result.STOPPED
        val prepared = try {
            Kdbx.prepareSave(o.db, key)
        } catch (e: Exception) {
            state = SaveState.Failed(SaveError.Other(e.message ?: e.javaClass.simpleName))
            return Result.STOPPED
        }
        val outcome = withContext(io) { write(o.file, prepared, expected, force) }
        if (open !== o) return Result.STOPPED
        return when (outcome) {
            is Outcome.Written -> {
                o.knownHash = outcome.hash
                o.fileKey = key
                o.knownMeta = outcome.meta
                state = SaveState.Idle
                if (merged) mergedCount++
                Result.DONE
            }
            Outcome.Changed -> {
                // Changed again after it was read: the next round compares with the version merged so far.
                if (expected != null) o.knownHash = expected
                Result.AGAIN
            }
            is Outcome.Error -> {
                state = SaveState.Failed(outcome.error)
                Result.STOPPED
            }
        }
    }

    private sealed interface Outcome {
        class Written(val hash: ByteArray, val meta: FileMeta?) : Outcome
        data object Changed : Outcome
        class Error(val error: SaveError) : Outcome
    }

    private fun write(file: File, prepared: Kdbx.PreparedSave, expected: ByteArray?, force: Boolean): Outcome = try {
        val current = file.readBytes()
        if (!force && expected != null && !DatabaseFile.sha256(current).contentEquals(expected)) {
            Outcome.Changed
        } else {
            val data = prepared.bytes()
            DatabaseFile.backup(file, current, backups)
            DatabaseFile.replace(file, data)
            if (!file.readBytes().contentEquals(data)) {
                // Not stored as written: put the previous version back rather than leave a damaged file.
                runCatching { DatabaseFile.replace(file, current) }
                Outcome.Error(SaveError.NotVerified)
            } else {
                Outcome.Written(DatabaseFile.sha256(data), DatabaseFile.meta(file))
            }
        }
    } catch (e: KdbxException) {
        Outcome.Error(SaveError.Other(e.message ?: e.javaClass.simpleName))
    } catch (_: IOException) {
        Outcome.Error(SaveError.Unreachable)
    } catch (_: SecurityException) {
        Outcome.Error(SaveError.Unreachable)
    } catch (e: OutOfMemoryError) {
        Outcome.Error(SaveError.Other(e.message ?: "Out of memory"))
    }

    // Following changes saved elsewhere

    /**
     * Looks for a version saved elsewhere and merges it in (a file SaveKey can only read is shown
     * as it is). Called every few seconds while the database is open, except while [paused]
     * (an open editor: its changes are merged when it saves).
     */
    fun check(paused: Boolean = false) {
        val o = open ?: return
        val key = o.key ?: return
        if (busy || paused || state is SaveState.Conflict) return
        busy = true
        scope.launch {
            try {
                if (o.writable) {
                    val found = withContext(io) { findConflictCopies(o.file) }.filter { it.id !in ignoredCopies }
                    if (open === o && found != conflictCopies) conflictCopies = found
                }
                val meta = withContext(io) { DatabaseFile.meta(o.file) }
                if (meta != null && meta == o.knownMeta) return@launch
                val look = withContext(io) { look(o.file, o.knownHash, o.fileKey ?: key) }
                if (open !== o) return@launch
                when (look) {
                    is Look.Unchanged -> o.knownMeta = meta
                    is Look.Changed -> {
                        if (o.writable) {
                            o.db.merge(look.database, preferOtherSettingsOnTie = true)
                            // This copy has changes the file lacks: save them.
                            if (!o.db.contentFingerprint().contentEquals(look.database.contentFingerprint())) pending = true
                        } else {
                            o.db.adoptContent(look.database)
                        }
                        o.knownHash = look.hash
                        o.knownMeta = meta
                        mergedCount++
                        o.onChanged()
                    }
                    Look.OtherKey -> state = SaveState.Conflict
                    is Look.Failed -> {} // perhaps half-written by a sync app: try again next time
                }
            } finally {
                busy = false
                if (pending) save()
            }
        }
    }

    /** Hides a conflict copy until the database is locked. */
    fun ignore(copy: ConflictCopy) {
        ignoredCopies.add(copy.id)
        conflictCopies = conflictCopies - copy
    }

    /**
     * Merges a conflict copy into the database (as KeePassXC merges), saves, and only then deletes
     * the copy, as on iPhone and Android.
     */
    fun merge(copy: ConflictCopy) {
        val o = open ?: return
        if (!o.writable || merging != null) return
        merging = copy.file.name
        scope.launch {
            try {
                while (busy) delay(100)
                if (open !== o) return@launch
                busy = true
                try {
                    val keys = listOfNotNull(o.key, o.fileKey).distinct()
                    val other = try {
                        withContext(io) { openCopy(copy.file, keys) }
                    } catch (_: KdbxException.InvalidCredentials) {
                        mergeResult = MergeResult.OtherKey(copy.file.name)
                        return@launch
                    } catch (e: KdbxException) {
                        mergeResult = MergeResult.Failed(e.message ?: e.javaClass.simpleName)
                        return@launch
                    } catch (_: Exception) {
                        mergeResult = MergeResult.Unreachable
                        return@launch
                    } catch (_: OutOfMemoryError) {
                        mergeResult = MergeResult.Unreachable
                        return@launch
                    }
                    if (open !== o) return@launch
                    o.db.merge(other)
                    o.onChanged()
                    // Keep the copy until the merged database is safely saved.
                    if (!runSaves(false) || open !== o) return@launch
                    val deleted = withContext(io) { runCatching { Files.deleteIfExists(copy.file.toPath()) }.getOrDefault(false) }
                    ignoredCopies.add(copy.id)
                    conflictCopies = conflictCopies - copy
                    mergeResult = MergeResult.Merged(copy.file.name, deleted)
                } finally {
                    busy = false
                    if (pending) save()
                }
            } finally {
                merging = null
            }
        }
    }

    /** Opens a conflict copy with the database's key (the one the file was read with too, after "Change master key"). */
    private fun openCopy(file: File, keys: List<CompositeKey>): Database {
        val data = file.readBytes()
        for (k in keys) {
            try {
                return Kdbx.open(data, k)
            } catch (_: KdbxException.InvalidCredentials) {
            }
        }
        throw KdbxException.InvalidCredentials
    }

    /** A new master key: the file is still read with the old one until the next save. */
    fun keyChanged(newKey: CompositeKey) {
        open?.key = newKey
    }

    private sealed interface Look {
        class Unchanged(val hash: ByteArray) : Look
        class Changed(val database: Database, val hash: ByteArray) : Look
        data object OtherKey : Look
        class Failed(val error: SaveError) : Look
    }

    /** Reads the file; if it isn't the version last read or written, opens it. */
    private fun look(file: File, expected: ByteArray?, key: CompositeKey): Look = try {
        val data = file.readBytes()
        val hash = DatabaseFile.sha256(data)
        if (expected == null || hash.contentEquals(expected)) Look.Unchanged(hash) else Look.Changed(Kdbx.open(data, key), hash)
    } catch (_: KdbxException.InvalidCredentials) {
        Look.OtherKey
    } catch (e: KdbxException) {
        Look.Failed(SaveError.Other(e.message ?: e.javaClass.simpleName))
    } catch (_: IOException) {
        Look.Failed(SaveError.Unreachable)
    } catch (_: SecurityException) {
        Look.Failed(SaveError.Unreachable)
    } catch (e: OutOfMemoryError) {
        Look.Failed(SaveError.Other(e.message ?: "Out of memory"))
    }
}

/** A copy a sync tool left next to the database. */
data class ConflictCopy(val file: File, val modified: Long) {
    val id: String get() = "${file.name}:$modified"
}

sealed interface MergeResult {
    data class Merged(val name: String, val deleted: Boolean) : MergeResult
    data class OtherKey(val name: String) : MergeResult
    data class Failed(val message: String) : MergeResult
    data object Unreachable : MergeResult
}

/** Conflict copies of [file] in its folder, newest first. */
fun findConflictCopies(file: File): List<ConflictCopy> =
    (file.absoluteFile.parentFile?.listFiles() ?: emptyArray())
        .filter { it.isFile && SyncConflictCopies.isConflictCopy(it.name, file.name) }
        .map { ConflictCopy(it, it.lastModified()) }
        .sortedByDescending { it.modified }
