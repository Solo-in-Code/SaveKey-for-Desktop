// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/** Secure notes: kept in the Notes folder, the note first, saved and read back. */
@OptIn(ExperimentalTestApi::class)
class SecureNotesUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()
    private val windowThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val key = CompositeKey.of("secret", null)
    private val clipboard = FakeClipboard()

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

    /** Home.kdbx with the starter groups, or without its Notes folder. */
    private fun database(withNotes: Boolean): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        if (!withNotes) db.deletePermanently(db.root.groups.single { it.name == "Notes" })
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, key)) }
    }

    private fun ComposeUiTest.opened(file: File): AppState {
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(file)!!
        val window = CoroutineScope(windowThread)
        val state = AppState(store, SecureClipboard(window, clipboard), DatabaseSaver(window, backups = tmp.newFolder("backups")),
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
    fun newNoteFromAnotherGroupMakesTheNotesFolder() = runComposeUiTest {
        val file = database(withNotes = false)
        val state = opened(file)

        // From the top group: "New note (in Notes)", a note editor without the login, saying where it goes.
        onNodeWithText("New note (in Notes)").performClick()
        onNodeWithText("New note").assertExists()
        onNodeWithTag("edit username").assertDoesNotExist()
        onNodeWithTag("edit password").assertDoesNotExist()
        onNodeWithTag("otp set up").assertDoesNotExist()
        onNodeWithTag("edit notes").assertDoesNotExist()
        onNodeWithText("Saved in “Notes”").assertExists()
        onNodeWithTag("edit title").performTextReplacement("Wi-Fi")
        onNodeWithTag("edit note").performTextReplacement("Network: Home\nKey: 1234")
        onNodeWithTag("save").performClick()
        saved(state)

        val notes = reopen(file).root.groups.single { it.name == "Notes" }
        assertEquals(7, notes.iconID)
        val note = notes.entries.single()
        assertEquals("Wi-Fi", note.title)
        assertEquals("", note.userName)
        assertEquals("Network: Home\nKey: 1234", note.notes)
        assertEquals(7, note.iconID)

        // Shown where it went: the Notes folder, which offers only notes.
        onNodeWithTag("note text").assertExists()
        onNodeWithTag("new entry").assertDoesNotExist()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun notesFolderOffersNotesOnly() = runComposeUiTest {
        val file = database(withNotes = true)
        val state = opened(file)
        onNodeWithText("Notes").performClick()
        onNodeWithText("No notes yet").assertExists()
        onNodeWithTag("new entry").assertDoesNotExist()

        onNodeWithTag("new note").performClick()
        onNodeWithText("Saved in “Notes”").assertExists()
        onNodeWithTag("edit title").performTextReplacement("Locker")
        onNodeWithTag("edit note").performTextReplacement("Code 42-17")
        onNodeWithTag("save").performClick()
        saved(state)
        assertEquals("Code 42-17", reopen(file).root.groups.single { it.name == "Notes" }.entries.single().notes)

        // The note first in its details, copied like a password; no separate Notes block.
        onNodeWithTag("note text").assertExists()
        onNodeWithTag("copy note").performClick()
        waitUntil(timeoutMillis = 5000) { clipboard.text == "Code 42-17" }

        // Editing it: still a note, without the login it doesn't have.
        onNodeWithTag("edit entry").performClick()
        onNodeWithText("Edit note").assertExists()
        onNodeWithTag("edit username").assertDoesNotExist()
        onNodeWithTag("edit note").assertExists()
        onNodeWithText("Cancel").performClick()
        onNodeWithText("Lock").performClick()
    }
}
