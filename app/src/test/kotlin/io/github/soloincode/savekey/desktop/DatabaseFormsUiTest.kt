// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.test.ComposeUiTest
import io.github.soloincode.savekey.desktop.ui.DatabasesScreen
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import io.github.soloincode.savekey.core.Argon2Variant
import io.github.soloincode.savekey.core.Cipher
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdbxException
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
import io.github.soloincode.savekey.desktop.ui.NewDatabaseScreen
import io.github.soloincode.savekey.desktop.ui.SaveKeyTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.Locale
import java.util.concurrent.Executors

/** New database, Database settings and Change master key, saved and read back. */
@OptIn(ExperimentalTestApi::class)
class DatabaseFormsUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()
    private val windowThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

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

    private fun state(store: DatabaseStore): AppState {
        val window = CoroutineScope(windowThread)
        return AppState(store, SecureClipboard(window, FakeClipboard()), DatabaseSaver(window, backups = tmp.newFolder("backups")),
            AppSettings(tmp.newFolder("settings")), window,
            quickUnlock = QuickUnlock.None, autoTyper = AutoTyper.None)
    }

    private fun ComposeUiTest.saved(state: AppState) {
        waitUntil(timeoutMillis = 15_000) { !state.saver.isBusy && state.saver.state == SaveState.Idle }
    }

    @Test
    fun newDatabase() = runComposeUiTest {
        val state = state(DatabaseStore(tmp.newFolder("config")))
        val folder = tmp.newFolder("databases")
        setContent { SaveKeyTheme(false) { NewDatabaseScreen(state, chooseTarget = { _, name -> File(folder, name.removeSuffix(".kdbx")) }) } }

        onNodeWithTag("database name").performTextReplacement("Family")
        onNodeWithTag("new password").performTextInput("correct horse battery")
        onNodeWithTag("confirm password").performTextInput("correct horse")
        onNodeWithText("The passwords do not match.").assertExists()
        onNodeWithTag("confirm password").performTextReplacement("correct horse battery")
        onNodeWithTag("create").performClick()
        waitUntil(timeoutMillis = 15_000) { state.screen is Screen.Open }

        val file = File(folder, "Family.kdbx")
        val db = Kdbx.open(file.readBytes(), CompositeKey.of("correct horse battery", null))
        assertEquals("Family", db.meta.databaseName)
        assertEquals(listOf("General", "Email", "Internet", "Banking", "Notes"), db.root.groups.map { it.name }.filter { it != "Recycle Bin" })
        assertEquals("Sample entry", db.root.groups.single { it.name == "Internet" }.entries.single().title)
        assertEquals(Cipher.AES256, db.settings.cipher)
        assertEquals(file.path, state.store.databases.single().path)
        if ("posix" in FileSystems.getDefault().supportedFileAttributeViews()) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
        }
        state.lock()
    }

    @Test
    fun importFromAnotherPasswordManagerIntoANewDatabase() = runComposeUiTest {
        val state = state(DatabaseStore(tmp.newFolder("config")))
        val folder = tmp.newFolder("databases")
        val export = tmp.newFile("bitwarden.json").apply {
            writeText("""{"encrypted": false, "folders": [{"id": "f1", "name": "Work"}], "items": [
              {"type": 1, "name": "GitHub", "folderId": "f1", "login": {"username": "ada", "password": "gh", "uris": [{"uri": "https://github.com"}]}},
              {"type": 1, "name": "Netflix", "login": {"username": "ada@example.com", "password": "nf"}},
              {"type": 2, "name": "Wi-Fi", "notes": "Key: 42", "secureNote": {"type": 0}}]}""")
        }
        val encrypted = tmp.newFile("encrypted.json").apply { writeText("""{"encrypted": true, "items": []}""") }
        var chosen = encrypted
        // The start screen, then the new database screen it leads to, as App shows them.
        setContent {
            SaveKeyTheme(false) {
                when (val s = state.screen) {
                    is Screen.NewDatabase -> NewDatabaseScreen(state, s.imported, chooseTarget = { _, name -> File(folder, name) })
                    else -> DatabasesScreen(state, chooseImport = { chosen })
                }
            }
        }

        // An export that can't be read says why, on the start screen.
        onNodeWithTag("import into new database").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("This export is encrypted", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(state.screen is Screen.Databases)

        chosen = export
        onNodeWithTag("import into new database").performClick()
        waitUntil(timeoutMillis = 5000) { state.screen is Screen.NewDatabase }
        onNodeWithTag("import summary").assertTextEquals("3 entries from Bitwarden go into this new database, with its folders as groups.")
        onNodeWithTag("new password").performTextInput("correct horse battery")
        onNodeWithTag("confirm password").performTextInput("correct horse battery")
        onNodeWithTag("create").performClick()
        waitUntil(timeoutMillis = 15_000) { state.screen is Screen.Open }

        // The export, and only it: its folders as groups, no starter folders or sample entry.
        val db = Kdbx.open(File(folder, "Passwords.kdbx").readBytes(), CompositeKey.of("correct horse battery", null))
        assertEquals(listOf("Work"), db.root.groups.map { it.name }.filter { it != "Recycle Bin" })
        assertEquals(listOf("Netflix", "Wi-Fi"), db.root.entries.map { it.title }.sorted())
        val github = db.root.groups.single { it.name == "Work" }.entries.single()
        assertEquals("ada" to "gh", github.userName to github.password)
        state.lock()
    }

    /** A small database that opens quickly. */
    private fun database(): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        db.createEntry(db.root).apply { title = "Mail"; password = "m4il" }
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, CompositeKey.of("secret", null))) }
    }

    private fun ComposeUiTest.openHome(state: AppState) {
        onNodeWithText("Home").performClick()
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 5000) { state.screen is Screen.Open }
    }

    @Test
    fun databaseSettingsAndMasterKey() = runComposeUiTest {
        val store = DatabaseStore(tmp.newFolder("config"))
        val file = database()
        store.add(file)!!
        val state = state(store)
        setContent { App(state) }
        openHome(state)

        // Name, default username and the cipher.
        onNodeWithTag("database settings").performClick()
        onNodeWithTag("settings name").performTextReplacement("Home and family")
        onNodeWithTag("default username").performTextReplacement("alice")
        onNodeWithTag("cipher").performScrollTo().performClick()
        onNodeWithText("ChaCha20").performClick()
        onNodeWithTag("page action").performClick()
        saved(state)
        val changed = Kdbx.open(file.readBytes(), CompositeKey.of("secret", null))
        assertEquals("Home and family", changed.meta.databaseName)
        assertEquals("alice", changed.meta.defaultUserName)
        assertEquals(Cipher.CHACHA20, changed.settings.cipher)

        // A new master key: the file opens with it, and no longer with the old one.
        onNodeWithTag("database settings").performClick()
        onNodeWithTag("change master key").performScrollTo().performClick()
        onNodeWithTag("new password").performTextInput("new secret")
        onNodeWithTag("confirm password").performTextInput("new secret")
        onNodeWithTag("page action").performClick()
        saved(state)
        assertNotNull(Kdbx.open(file.readBytes(), CompositeKey.of("new secret", null)))
        try {
            Kdbx.open(file.readBytes(), CompositeKey.of("secret", null))
            fail("the old master key still opens the file")
        } catch (_: KdbxException.InvalidCredentials) {
        }
        assertTrue(state.database != null)
        state.lock()
    }
}
