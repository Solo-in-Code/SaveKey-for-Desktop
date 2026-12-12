// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import io.github.soloincode.savekey.core.Argon2Variant
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdfParameters
import io.github.soloincode.savekey.desktop.data.AppSettings
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseSaver
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.SaveState
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/** The whole way through the window: list → unlock → find an entry → copy its password → lock. */
@OptIn(ExperimentalTestApi::class)
class AppUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()

    @Before
    fun english() = Locale.setDefault(Locale.ENGLISH)

    /** Stands in for the window's thread, which the saver and the clipboard work on. */
    private val windowThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @After
    fun restore() {
        Locale.setDefault(original)
        windowThread.close()
    }

    /** A small database that opens quickly (Argon2id with 1 MiB). */
    private fun database(): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        val banking = db.root.groups.first { it.name == "Banking" }
        db.createEntry(banking).apply { title = "Bank"; userName = "alice"; password = "correct horse" }
        db.createEntry(db.root).apply { title = "Mail"; userName = "alice@example.org"; password = "m4il" }
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, CompositeKey.of("secret", null))) }
    }

    private fun ComposeUiTest.state(store: DatabaseStore, fake: FakeClipboard = FakeClipboard()): AppState {
        val window = CoroutineScope(windowThread)
        return AppState(store, SecureClipboard(window, fake), DatabaseSaver(window, backups = tmp.newFolder("backups")),
            AppSettings(tmp.newFolder("settings")), window)
    }

    private fun ComposeUiTest.unlock(state: AppState) {
        onNodeWithText("Home").performClick()
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 5000) { state.screen is Screen.Open }
    }

    /** Waits until the change is in the file. */
    private fun ComposeUiTest.saved(state: AppState) {
        waitUntil(timeoutMillis = 10_000) { !state.saver.isBusy && state.saver.state == SaveState.Idle }
    }

    private fun reopen(file: File) = Kdbx.open(file.readBytes(), CompositeKey.of("secret", null))

    @Test
    fun newEditDelete() = runComposeUiTest {
        val store = DatabaseStore(tmp.newFolder("config"))
        val file = database()
        store.add(file)!!
        val state = state(store)
        setContent { App(state) }
        unlock(state)

        // A new entry in the database's top group, with a generated password.
        onNodeWithText("New entry").performClick()
        onNodeWithTag("edit title").performTextInput("Phone")
        onNodeWithTag("edit username").performTextClearance()
        onNodeWithTag("edit username").performTextInput("bob")
        onNodeWithTag("generate").performClick()
        onNodeWithTag("save").performClick()
        saved(state)
        val phone = reopen(file).root.entries.single { it.title == "Phone" }
        assertEquals("bob", phone.userName)
        assertEquals(20, phone.password.length)

        // Edited: a change, then Cancel asks before discarding it.
        onNodeWithTag("edit entry").performClick()
        onNodeWithTag("edit notes").performTextInput("PIN in the drawer")
        onNodeWithText("Cancel").performClick()
        onNodeWithText("Keep editing").performClick()
        onNodeWithTag("save").performClick()
        saved(state)
        assertEquals("PIN in the drawer", reopen(file).root.entries.single { it.title == "Phone" }.notes)

        // Deleted: moved to the Recycle Bin.
        onNodeWithTag("delete entry").performClick()
        onNodeWithTag("confirm").performClick()
        saved(state)
        val after = reopen(file)
        assertTrue(after.root.entries.none { it.title == "Phone" })
        assertTrue(after.recycleBin!!.entries.any { it.title == "Phone" })
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun settingsApplyAtOnce() = runComposeUiTest {
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(database())!!
        val state = state(store)
        setContent { App(state) }

        onNodeWithText("Settings").performClick()
        onNodeWithTag("language").performClick()
        onNodeWithText("Deutsch").performClick()
        waitForIdle()
        onNodeWithText("Einstellungen").assertExists()
        onNodeWithText("Wie auf dem Computer", substring = true).assertDoesNotExist()

        onNodeWithTag("language").performClick()
        onNodeWithText("Wie auf dem Computer", substring = true).performClick()
        waitForIdle()
        onNodeWithText("Settings").assertExists()
        assertEquals(Locale.ENGLISH, Locale.getDefault())

        onNodeWithTag("Show passwords by default").performClick()
        assertTrue(state.settings.showPasswordsByDefault)
        onNodeWithTag("settings done").performClick()
        unlock(state)
        onNodeWithText("Mail").performClick()
        onNodeWithText("m4il").assertExists()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun unlockFindCopyLock() = runComposeUiTest {
        val fake = FakeClipboard()
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(database())!!
        val state = state(store, fake)
        setContent { App(state) }

        onNodeWithText("Home").performClick()
        onNodeWithTag("password").performTextInput("wrong")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodes(hasText("Wrong password or key file.")).fetchSemanticsNodes().isNotEmpty() }

        onNodeWithTag("password").performTextClearance()
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 5000) { state.screen is Screen.Open }

        onNodeWithText("Mail").assertExists()
        onNodeWithTag("search").performTextInput("bank")
        onNodeWithText("1 result").assertExists()
        onNode(hasText("Bank") and hasTestTag("entries").not()).assertExists()
        onNodeWithText("Bank", useUnmergedTree = true).performClick()
        onNodeWithTag("copy Password").performClick()
        assertEquals("correct horse", fake.text)
        onNodeWithTag("copied").assertExists()

        onNodeWithText("Lock").performClick()
        assertEquals("", fake.text)
        assertNull(state.database)
        assertEquals(Screen.Databases, state.screen)
    }
}
