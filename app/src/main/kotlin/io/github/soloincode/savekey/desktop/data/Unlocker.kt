// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdbxException
import java.io.File

/**
 * A database just opened, with the key that opened it (kept in memory to save changes later) and
 * the hash of the file as read (to notice changes saved elsewhere).
 */
class Unlocked(val database: Database, val key: CompositeKey, val fileHash: ByteArray = ByteArray(0))

/** Why a database didn't open. The app shows [Wrong] and [Unreachable] in its own words. */
sealed interface UnlockError {
    data object Wrong : UnlockError
    data object Unreachable : UnlockError
    data object NotKeePass : UnlockError

    /** Anything else: the engine's message (in English, as on Android and iPhone). */
    data class Other(val message: String) : UnlockError
}

object Unlocker {
    /**
     * Opens the database. With a key file and no password, tries "no password" first and then an
     * empty password, because some apps include an empty password alongside the key file (as on
     * Android and iPhone). Slow (the key derivation): call it off the UI thread.
     */
    fun open(data: ByteArray, password: String, keyData: ByteArray?): Unlocked {
        fun with(key: CompositeKey) = Unlocked(Kdbx.open(data, key), key)
        if (password.isEmpty() && keyData != null) {
            return try {
                with(CompositeKey.of(null, keyData))
            } catch (_: KdbxException.InvalidCredentials) {
                with(CompositeKey.of("", keyData))
            }
        }
        return with(CompositeKey.of(password, keyData))
    }

    /** Reads the files and opens the database; the error, if it doesn't open. */
    fun open(file: File, password: String, keyFile: File?): Result<Unlocked> =
        try {
            val data = file.readBytes()
            val opened = open(data, password, keyFile?.readBytes())
            Result.success(Unlocked(opened.database, opened.key, DatabaseFile.sha256(data)))
        } catch (e: Exception) {
            Result.failure(UnlockFailure(describe(e)))
        } catch (e: OutOfMemoryError) {
            Result.failure(UnlockFailure(UnlockError.Other(e.message ?: "Out of memory")))
        }

    /** Opens the database with a key kept by quick unlock. */
    fun open(file: File, key: CompositeKey): Result<Unlocked> =
        try {
            val data = file.readBytes()
            Result.success(Unlocked(Kdbx.open(data, key), key, DatabaseFile.sha256(data)))
        } catch (e: Exception) {
            Result.failure(UnlockFailure(describe(e)))
        } catch (e: OutOfMemoryError) {
            Result.failure(UnlockFailure(UnlockError.Other(e.message ?: "Out of memory")))
        }

    fun describe(e: Throwable): UnlockError = when (e) {
        is KdbxException.InvalidCredentials -> UnlockError.Wrong
        is KdbxException.NotAKeePassFile -> UnlockError.NotKeePass
        is KdbxException -> UnlockError.Other(e.message ?: e.javaClass.simpleName)
        is java.io.IOException, is SecurityException -> UnlockError.Unreachable
        else -> UnlockError.Other(e.message ?: e.javaClass.simpleName)
    }
}

class UnlockFailure(val error: UnlockError) : Exception(error.toString())
