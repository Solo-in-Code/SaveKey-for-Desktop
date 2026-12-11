// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.getValue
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
class AppState(val store: DatabaseStore, val clipboard: SecureClipboard) {
    var screen by mutableStateOf<Screen>(Screen.Databases)

    var database by mutableStateOf<Database?>(null)
        private set

    /** Kept while unlocked, to save changes (as the iPhone and Android apps do). */
    var key: CompositeKey? = null
        private set

    fun unlock(ref: DatabaseRef) {
        screen = Screen.Unlock(ref)
    }

    fun unlocked(ref: DatabaseRef, keyFilePath: String?, unlocked: Unlocked) {
        database = unlocked.database
        key = unlocked.key
        screen = Screen.Open(store.unlocked(ref, keyFilePath))
    }

    fun lock() {
        database = null
        key = null
        clipboard.clearNow()
        screen = Screen.Databases
    }
}
