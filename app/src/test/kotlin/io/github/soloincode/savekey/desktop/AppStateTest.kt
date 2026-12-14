// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.Argon2Variant
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdfParameters
import io.github.soloincode.savekey.desktop.data.AppSettings
import io.github.soloincode.savekey.desktop.data.AutoTyper
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseSaver
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import io.github.soloincode.savekey.desktop.data.Unlocker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.Executors

class AppStateTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Stands in for the window's thread. */
    private val thread = Executors.newSingleThreadExecutor()
    private val window = CoroutineScope(thread.asCoroutineDispatcher())
    private val clipboard = FakeClipboard()

    @After
    fun close() {
        thread.shutdownNow()
        TemporaryFiles.override = null
    }

    @org.junit.Before
    fun privateTemporaryFiles() {
        TemporaryFiles.override = java.io.File(tmp.root, "attachments")
    }

    private fun <T> onWindow(block: () -> T): T = thread.submit(block).get()

    /** An app with a database open: Home.kdbx with a key file. */
    private fun opened(configure: AppSettings.() -> Unit = {}): AppState {
        val base = tmp.newFolder()
        val settings = AppSettings(java.io.File(base, "settings")).apply(configure)
        val store = DatabaseStore(java.io.File(base, "config"))
        val keyFile = java.io.File(base, "Home.key").apply { writeBytes(ByteArray(64) { it.toByte() }) }
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val file = java.io.File(base, "Home.kdbx").apply {
            writeBytes(Kdbx.save(Database.create("Home", fast), CompositeKey.of("secret", keyFile.readBytes())))
        }
        val ref = store.add(file)!!
        val state = AppState(store, SecureClipboard(window, clipboard), DatabaseSaver(window, backups = java.io.File(base, "backups")),
            settings, window,
            quickUnlock = QuickUnlock.None, autoTyper = AutoTyper.None)
        val unlocked = Unlocker.open(file, "secret", keyFile).getOrThrow()
        onWindow { state.unlocked(ref, keyFile.path, unlocked) }
        return state
    }

    @Test
    fun locksSoonAfterGoingToTheBackgroundWhenSetToImmediately() {
        val state = opened { changeLockTimeout(0) }
        onWindow { state.inBackground(true) }
        Thread.sleep(1000)
        assertNull(onWindow { state.database })
        assertEquals(Screen.Databases, onWindow { state.screen })
    }

    @Test
    fun comingBackInTimeKeepsItOpen() {
        val state = opened { changeLockTimeout(0) }
        onWindow {
            state.inBackground(true)
            // Switching to one of SaveKey's own dialogs passes through having no active window.
            state.inBackground(false)
        }
        Thread.sleep(1000)
        assertNotNull(onWindow { state.database })
    }

    @Test
    fun neverLocksWhenSetToNever() {
        val state = opened { changeLockTimeout(-1) }
        onWindow { state.inBackground(true) }
        Thread.sleep(1000)
        assertNotNull(onWindow { state.database })
    }

    @Test
    fun clipboardStaysWhenLockingIfAsked() {
        val state = opened { changeClearClipboardOnLock(false) }
        onWindow {
            state.clipboard.copy("m4il", "Password")
            state.lock()
        }
        assertEquals("m4il", clipboard.get())
        onWindow { state.quit() }
        assertEquals("quitting always clears it", "", clipboard.get())
    }

    @Test
    fun lockingRemovesOpenedAttachments() {
        val state = opened()
        val file = TemporaryFiles.write("scan.pdf", byteArrayOf(1))
        onWindow { state.lock() }
        assertEquals(false, file.exists())
    }

    @Test
    fun keyFilesAreRememberedOnlyIfAllowed() {
        assertNotNull(opened().store.databases.single().keyFilePath)
        assertNull(opened { changeRememberKeyFiles(false) }.store.databases.single().keyFilePath)
    }
}
