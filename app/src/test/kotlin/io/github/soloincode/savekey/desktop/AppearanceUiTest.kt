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
import org.junit.Assert.assertTrue
import java.util.Locale
import java.util.concurrent.Executors

/** The top group's and the Recycle Bin's labels, and Settings › Colours. */
@OptIn(ExperimentalTestApi::class)
class AppearanceUiTest {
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
        // Made by someone whose KeePass is in German.
        db.ensureRecycleBin().name = "Papierkorb"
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

    @Test
    fun topGroupIsCalledDatabase() = runComposeUiTest {
        opened(database())
        onNodeWithText("Database").assertExists()
        onNodeWithText("Root").assertDoesNotExist()
        // The Recycle Bin in the person's language, whatever the file calls it.
        onNodeWithText("Recycle Bin").assertExists()
        onNodeWithText("Papierkorb").assertDoesNotExist()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun coloursAreBlueUnlessOrangeIsChosen() = runComposeUiTest {
        val state = opened(database())
        assertEquals(AppSettings.Colours.BLUE, state.settings.colours)
        onNodeWithText("Settings").performClick()
        onNodeWithTag("colours").performScrollTo().performClick()
        onNodeWithText("Orange").performClick()
        assertEquals(AppSettings.Colours.ORANGE, state.settings.colours)
        assertEquals("remembered", AppSettings.Colours.ORANGE, AppSettings(settingsDir).colours)
    }
}
