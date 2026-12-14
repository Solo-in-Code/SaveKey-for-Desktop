// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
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
import io.github.soloincode.savekey.desktop.data.SaveState
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/** Duplicate, Move, and history with Restore, saved and read back. */
@OptIn(ExperimentalTestApi::class)
class EntryActionsUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()
    private val windowThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val key = CompositeKey.of("secret", null)

    @Before
    fun english() {
        Locale.setDefault(Locale.ENGLISH)
        TemporaryFiles.override = File(tmp.root, "attachments")
    }

    @After
    fun restore() {
        Locale.setDefault(original)
        windowThread.close()
        TemporaryFiles.override = null
    }

    /** Home.kdbx with the starter groups, "Mail" (with one earlier version) and a Work group holding a Projects group. */
    private fun database(): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        db.createEntry(db.root).apply {
            title = "Mail (old)"
            password = "old"
            backupToHistory(10)
            title = "Mail"
            password = "m4il"
        }
        val work = db.createGroup("Work", db.root)
        db.createGroup("Projects", work)
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, key)) }
    }

    private fun ComposeUiTest.opened(file: File): AppState {
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(file)!!
        val window = CoroutineScope(windowThread)
        val state = AppState(store, SecureClipboard(window, FakeClipboard()), DatabaseSaver(window, backups = tmp.newFolder("backups")),
            AppSettings(tmp.newFolder("settings")), window,
            quickUnlock = QuickUnlock.None, autoTyper = AutoTyper.None)
        setContent { App(state) }
        onNodeWithText("Home").performClick()
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 5000) { state.screen is Screen.Open }
        return state
    }

    private fun ComposeUiTest.saved(state: AppState) {
        waitUntil(timeoutMillis = 10_000) { !state.saver.isBusy && state.saver.state == SaveState.Idle }
    }

    private fun reopen(file: File) = Kdbx.open(file.readBytes(), key)

    @Test
    fun duplicateAndMove() = runComposeUiTest {
        val file = database()
        val state = opened(file)
        onNodeWithText("Mail").performClick()

        // Duplicate: "Mail (copy)" beside it, with the same content and no history.
        onNodeWithTag("duplicate entry").performClick()
        saved(state)
        var db = reopen(file)
        val mail = db.root.entries.single { it.title == "Mail" }
        val copy = db.root.entries.single { it.title == "Mail (copy)" }
        assertEquals("m4il", copy.password)
        assertNotEquals(mail.uuid, copy.uuid)
        assertTrue(copy.history.isEmpty())

        // The copy (now selected) moved to Banking.
        onNodeWithTag("move entry").performClick()
        onNodeWithTag("group Banking").performClick()
        saved(state)
        db = reopen(file)
        assertTrue(db.root.groups.single { it.name == "Banking" }.entries.any { it.title == "Mail (copy)" })
        assertTrue(db.root.entries.none { it.title == "Mail (copy)" })

        // A group can't move into its own subgroup; it can move into another group.
        onNodeWithText("Work").performClick()
        onNodeWithTag("move group").performClick()
        onNodeWithTag("group Projects").assertHasNoClickAction()
        onNodeWithTag("group Email").performClick()
        saved(state)
        db = reopen(file)
        assertTrue(db.root.groups.single { it.name == "Email" }.groups.any { it.name == "Work" })
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun historyAndRestore() = runComposeUiTest {
        val file = database()
        val state = opened(file)
        onNodeWithText("Mail").performClick()

        // The earlier version, read-only, then restored: the current one goes into the history.
        onNodeWithTag("version 0").performClick()
        onNodeWithText("Previous version").assertExists()
        onNodeWithText("Mail (old)").assertExists()
        onNodeWithTag("restore").performClick()
        onNodeWithTag("confirm").performClick()
        saved(state)
        val entry = reopen(file).root.entries.single()
        assertEquals("Mail (old)", entry.title)
        assertEquals("old", entry.password)
        assertEquals(listOf("Mail (old)", "Mail"), entry.history.map { it.title })

        // A version deleted from the history: the newest, "Mail".
        onNodeWithTag("delete version 0").performClick()
        saved(state)
        assertEquals(listOf("Mail (old)"), reopen(file).root.entries.single().history.map { it.title })
        onNodeWithText("Lock").performClick()
    }
}
