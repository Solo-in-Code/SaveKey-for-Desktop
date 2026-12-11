// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database

/** The screens of the window. */
sealed interface Screen {
    data object Databases : Screen
    data class Unlock(val ref: DatabaseRef) : Screen
    data class Open(val ref: DatabaseRef) : Screen
}

/**
 * What the window shows, and the open database with its key, held only in memory. Locking drops
 * them and clears a copied value, so a database is never left unlocked.
 */
class AppState(val store: DatabaseStore, val clipboard: SecureClipboard, val saver: DatabaseSaver) {
    var screen by mutableStateOf<Screen>(Screen.Databases)

    var database by mutableStateOf<Database?>(null)
        private set

    /** Kept while unlocked, to save changes (as the iPhone and Android apps do). */
    var key: CompositeKey? = null
        private set

    /** False if SaveKey can't write the file: then nothing can be edited. */
    var isWritable by mutableStateOf(false)
        private set

    /** Goes up after every change, so screens showing the database draw it again. */
    var changes by mutableIntStateOf(0)
        private set

    /** True while an entry editor is open: changes from elsewhere wait until it closes. */
    var editing by mutableStateOf(false)

    fun unlock(ref: DatabaseRef) {
        screen = Screen.Unlock(ref)
    }

    fun unlocked(ref: DatabaseRef, keyFilePath: String?, unlocked: Unlocked) {
        database = unlocked.database
        key = unlocked.key
        isWritable = DatabaseFile.isWritable(ref.file)
        editing = false
        changes++
        saver.start(ref.file, unlocked.database, unlocked.key, unlocked.fileHash, isWritable) { changes++ }
        screen = Screen.Open(store.unlocked(ref, keyFilePath))
    }

    /** Call after changing the database: redraws the screens and saves the file. */
    fun commit() {
        changes++
        if (isWritable) saver.save()
    }

    fun lock() {
        saver.stop()
        database = null
        key = null
        editing = false
        clipboard.clearNow()
        screen = Screen.Databases
    }
}
