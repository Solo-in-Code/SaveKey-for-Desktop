// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsNotEnabled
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
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import io.github.soloincode.savekey.desktop.ui.ImportExportFiles
import io.github.soloincode.savekey.desktop.ui.chooseFile
import io.github.soloincode.savekey.desktop.ui.chooseSaveFile
import io.github.soloincode.savekey.desktop.data.SaveState
import androidx.compose.ui.test.onAllNodesWithTag
import org.junit.Assert.assertTrue
import org.junit.Assert.assertTrue
import java.util.Locale
import java.util.concurrent.Executors

/** Database settings › Import and export, with the file dialogs answered by the test. */
@OptIn(ExperimentalTestApi::class)
class ImportExportUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()
    private val windowThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val key = CompositeKey.of("secret", null)
    private val clipboard = FakeClipboard()
    private val settingsDir by lazy { tmp.newFolder("settings") }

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

    /** Home.kdbx with the starter groups. */
    private fun database(): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        db.root.name = "Root"
        val e = db.createEntry(db.root)
        e.title = "Mail"
        e.userName = "ada"
        e.password = "ab12!?"
        e.tags = listOf("work", "mail")
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, key)) }
    }

    private fun ComposeUiTest.opened(file: File): AppState {
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(file)!!
        val window = CoroutineScope(windowThread)
        val state = AppState(store, SecureClipboard(window, clipboard), DatabaseSaver(window, backups = tmp.newFolder("backups")),
            AppSettings(settingsDir), window,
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

    @After
    fun dialogs() {
        ImportExportFiles.chooseImport = { chooseFile(it) }
        ImportExportFiles.chooseExport = { title, name -> chooseSaveFile(title, name) }
    }

    @Test
    fun importsABitwardenExportIntoANewGroup() = runComposeUiTest {
        val file = database()
        val state = opened(file)
        val export = tmp.newFile("bitwarden.json").apply {
            writeText("""{"encrypted": false, "folders": [], "items": [
              {"type": 1, "name": "GitHub", "login": {"username": "ada", "password": "gh", "uris": [{"uri": "https://github.com"}]}},
              {"type": 2, "name": "Wi-Fi", "notes": "Key: 42", "secureNote": {"type": 0}}]}""")
        }
        ImportExportFiles.chooseImport = { export }
        onNodeWithText("Database settings").performClick()
        onNodeWithTag("import").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("confirm import").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("2 entries from Bitwarden", substring = true).assertExists()
        onNodeWithTag("confirm import").performClick()
        waitUntil(timeoutMillis = 10_000) { !state.saver.isBusy && state.saver.state == SaveState.Idle && onAllNodesWithTag("ok").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("ok").performClick()

        val group = reopen(file).root.groups.single { it.name.startsWith("Imported from Bitwarden (") }
        assertEquals(listOf("GitHub", "Wi-Fi"), group.entries.map { it.title }.sorted())
    }

    @Test
    fun saysWhatIsWrongWithAFile() = runComposeUiTest {
        opened(database())
        ImportExportFiles.chooseImport = { tmp.newFile("x.json").apply { writeText("""{"encrypted": true, "items": []}""") } }
        onNodeWithText("Database settings").performClick()
        onNodeWithTag("import").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("ok").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("This export is encrypted", substring = true).assertExists()
    }

    @Test
    fun exportsAfterTheWarning() = runComposeUiTest {
        opened(database())
        val target = File(tmp.root, "out.json")
        ImportExportFiles.chooseExport = { _, name -> assertEquals("SaveKey export.json", name); target }
        onNodeWithText("Database settings").performClick()
        onNodeWithTag("export").performScrollTo().performClick()
        onNodeWithText("An export isn’t encrypted", substring = true).assertExists()
        onNodeWithTag("export bitwarden").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("ok").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(target.readText().contains("\"encrypted\": false"))
        if (!System.getProperty("os.name").lowercase().startsWith("windows")) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(target.toPath())))
        }
    }
}
