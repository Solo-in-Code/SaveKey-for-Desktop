// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.applySettings
import io.github.soloincode.savekey.core.noteMasterKeyChanged
import io.github.soloincode.savekey.desktop.browser.BrowserChannel
import io.github.soloincode.savekey.desktop.browser.BrowserHosts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.Path

/** The screens of the window. */
sealed interface Screen {
    data object Databases : Screen
    data class Unlock(val ref: DatabaseRef) : Screen
    data class Open(val ref: DatabaseRef) : Screen
    data object NewDatabase : Screen
}

/**
 * What the window shows, and the open database with its key, held only in memory. Locking drops
 * them and clears a copied value, so a database is never left unlocked.
 */
class AppState(
    val store: DatabaseStore,
    val clipboard: SecureClipboard,
    val saver: DatabaseSaver,
    val settings: AppSettings,
    private val scope: CoroutineScope,
    /** Website logos, downloaded only while "Show website icons" is on. */
    val websiteIcons: WebsiteIconStore = WebsiteIconStore(scope),
    /** Quick unlock on this computer (the keyring and the system's prompt). */
    val quickUnlock: QuickUnlock = QuickUnlock.forThisComputer(),
    /** Types into other apps (the desktop's Remote Desktop portal on Wayland). */
    val autoTyper: AutoTyper = AutoTyper.forThisDesktop(),
    /** Where browser integration sets SaveKey up in the browsers, and the socket they reach it on. */
    browserHosts: BrowserHosts = BrowserHosts.forThisComputer(File(AppDirs.config, "browser")),
    browserSocket: Path = BrowserChannel.socketPath(),
) {
    /** Browser integration (KeePassXC-Browser), on while its setting is. */
    val browser = BrowserIntegration(this, scope, browserHosts, browserSocket)

    /** Shows SaveKey's window (a browser asks for something). */
    var bringToFront: () -> Unit = {}

    /** Minimises SaveKey's window, so the app used before it gets the keyboard back (auto-type). */
    var minimizeWindow: () -> Unit = {}

    var screen by mutableStateOf<Screen>(Screen.Databases)

    /** The open database's keyboard shortcuts; the window passes it keys no field used. */
    var shortcuts: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null

    /** Settings are shown over the current screen, which stays as it was. */
    var showingSettings by mutableStateOf(false)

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

    fun unlocked(ref: DatabaseRef, keyFilePath: String?, unlocked: Unlocked, readOnly: Boolean = ref.opensReadOnly, quickUnlock: Boolean = ref.quickUnlock) {
        database = unlocked.database
        key = unlocked.key
        // Read-only when asked ("Open read-only"), or when the file can't be written.
        isWritable = !readOnly && DatabaseFile.isWritable(ref.file)
        editing = false
        changes++
        saver.start(ref.file, unlocked.database, unlocked.key, unlocked.fileHash, isWritable) { changes++ }
        // Key files are remembered unless "Remember key files" is off (as on iPhone and Android).
        screen = Screen.Open(store.unlocked(ref, keyFilePath.takeIf { settings.rememberKeyFiles }, readOnly = readOnly, quickUnlock = quickUnlock))
        browser.databaseChanged(open = true)
    }

    /**
     * The browser extension asked to unlock: the unlock screen of the database used last, unless
     * another screen is in use.
     */
    fun unlockForBrowser() {
        if (database != null) return
        if (screen == Screen.Databases && !showingSettings) store.databases.firstOrNull()?.let(::unlock)
        bringToFront()
    }

    /** Browser integration's switch in Settings. */
    fun changeBrowserIntegration(on: Boolean) {
        settings.changeBrowserIntegration(on)
        browser.apply(on)
    }

    /** Removes a database from the start screen, and its quick unlock key from the keyring. */
    fun forget(ref: DatabaseRef) {
        store.remove(ref)
        if (ref.quickUnlock) scope.launch(kotlinx.coroutines.Dispatchers.IO) { quickUnlock.delete(ref.path) }
    }

    /**
     * A new master key (Database settings): saved at once. The file is still read with the old key
     * until then, so changes saved elsewhere meanwhile are merged in first. [keyFilePath] is the
     * key file to offer when unlocking next time (if key files are remembered).
     */
    fun changeMasterKey(newKey: CompositeKey, keyFilePath: String?) {
        val db = database ?: return
        key = newKey
        db.noteMasterKeyChanged()
        saver.keyChanged(newKey)
        // Quick unlock keeps working with the new key, as on iPhone.
        (screen as? Screen.Open)?.ref?.takeIf { it.quickUnlock }?.let { ref ->
            val raw = newKey.rawKey.copyOf()
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                quickUnlock.store(ref.path, raw)
                raw.fill(0)
            }
        }
        (screen as? Screen.Open)?.let { screen = Screen.Open(store.unlocked(it.ref, keyFilePath.takeIf { settings.rememberKeyFiles })) }
        commit()
    }

    /** New encryption settings (Database settings): saved at once, which derives the key again. */
    fun updateSettings(newSettings: DatabaseSettings) {
        val db = database ?: return
        db.applySettings(newSettings)
        commit()
    }

    /** Call after changing the database: redraws the screens and saves the file. */
    fun commit() {
        changes++
        if (isWritable) saver.save()
    }

    /** Locks. The clipboard is cleared too, unless "Clear clipboard when locking" is off. */
    fun lock(clearClipboard: Boolean = settings.clearClipboardOnLock) {
        background?.cancel()
        background = null
        saver.stop()
        val wasOpen = database != null
        browser.pending?.refuse()
        database = null
        key = null
        editing = false
        if (clearClipboard) clipboard.clearNow()
        // Attachments opened in other apps go with the database (as on Android).
        TemporaryFiles.clear()
        screen = Screen.Databases
        if (wasOpen) browser.databaseChanged(open = false)
    }

    /**
     * Closing SaveKey locks and always clears a copied value: nothing would be left to clear it
     * when its time is up.
     */
    fun quit() {
        lock(clearClipboard = true)
        autoTyper.close()
        browser.close()
    }

    init {
        if (settings.browserIntegration) browser.apply(true)
    }

    private var background: Job? = null

    /**
     * SaveKey went to the background (none of its windows is active) or came back. In the
     * background, the database locks after "Lock in background after", as on iPhone and Android.
     * "Immediately" waits a moment, as switching between SaveKey's own windows (a dialog) passes
     * through having none active.
     */
    fun inBackground(yes: Boolean) {
        background?.cancel()
        background = null
        if (!yes || database == null) return
        val seconds = settings.lockTimeout
        if (seconds < 0) return
        background = scope.launch {
            delay(if (seconds == 0) BRIEFLY_MS else seconds * 1000L)
            background = null
            if (database != null) lock()
        }
    }

    private companion object {
        const val BRIEFLY_MS = 300L
    }
}
