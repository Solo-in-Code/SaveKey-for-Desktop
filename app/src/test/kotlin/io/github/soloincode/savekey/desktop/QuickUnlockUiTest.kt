// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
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
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.DatabaseSaver
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.SaveState
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertTextEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

/** Quick unlock on the unlock screen, with a pretend keyring and system prompt. */
@OptIn(ExperimentalTestApi::class)
class QuickUnlockUiTest {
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

    private fun database(): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, key)) }
    }

    /** A pretend keyring and system prompt. */
    private class FakeQuickUnlock(var availability: QuickUnlock.Availability = QuickUnlock.Availability.Ready) : QuickUnlock {
        val keys = mutableMapOf<String, ByteArray>()
        var answer = QuickUnlock.Result.OK
        var asked = 0
        override fun availability() = availability
        override fun store(path: String, rawKey: ByteArray): Boolean { keys[path] = rawKey.copyOf(); return true }
        override fun authenticate(reason: String): QuickUnlock.Result { asked++; return answer }
        override fun load(path: String) = keys[path]?.copyOf()
        override fun delete(path: String) { keys.remove(path) }
    }

    private lateinit var state: AppState
    private lateinit var store: DatabaseStore

    private fun ComposeUiTest.start(file: File, quick: FakeQuickUnlock, autoPrompt: Boolean = true) {
        store = DatabaseStore(tmp.newFolder())
        store.add(file)!!
        val window = CoroutineScope(windowThread)
        val settings = AppSettings(tmp.newFolder()).apply { changeAutoPromptQuickUnlock(autoPrompt) }
        state = AppState(store, SecureClipboard(window, clipboard), DatabaseSaver(window, backups = tmp.newFolder()), settings, window,
            quickUnlock = quick)
        setContent { App(state) }
        onNodeWithText("Home").performClick()
    }

    private fun ComposeUiTest.unlockWithPassword(quickUnlock: Boolean) {
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("quick unlock switch").fetchSemanticsNodes().isNotEmpty() }
        if (quickUnlock) onNodeWithTag("quick unlock switch").performClick()
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 20_000) { state.screen is Screen.Open }
    }

    private fun ComposeUiTest.lockAndOpenAgain() {
        onNodeWithText("Lock").performClick()
        waitUntil(timeoutMillis = 20_000) { state.screen !is Screen.Open }
        state.screen = Screen.Databases
        waitForIdle()
        onNodeWithText("Home").performClick()
    }

    @Test
    fun turnedOnWithThePasswordThenUnlocksByItself() = runComposeUiTest {
        val file = database()
        val quick = FakeQuickUnlock()
        start(file, quick)
        onNodeWithTag("quick unlock").assertDoesNotExist()
        unlockWithPassword(quickUnlock = true)
        assertArrayEquals(key.rawKey, quick.keys.getValue(file.absolutePath))
        assertTrue(store.databases.single().quickUnlock)

        // A new master key (Database settings) is kept instead, as on iPhone.
        val newKey = CompositeKey.of("new secret", null)
        windowThread.executor.execute { state.changeMasterKey(newKey, null) }
        waitUntil(timeoutMillis = 20_000) { quick.keys[file.absolutePath]?.contentEquals(newKey.rawKey) == true && !state.saver.isBusy }
        waitUntil(timeoutMillis = 20_000) { !state.saver.isBusy && state.saver.state == SaveState.Idle }

                // Next time it asks the system at once, and opens with the kept key.
        lockAndOpenAgain()
        waitUntil(timeoutMillis = 20_000) { state.screen is Screen.Open }
        assertEquals(1, quick.asked)
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun cancellingKeepsThePasswordWay() = runComposeUiTest {
        val file = database()
        val quick = FakeQuickUnlock().apply { keys[file.absolutePath] = key.rawKey; answer = QuickUnlock.Result.CANCELLED }
        start(file, quick, autoPrompt = false)
        store.unlocked(store.databases.single(), null, quickUnlock = true)
        state.screen = Screen.Databases
        waitForIdle()
        onNodeWithText("Home").performClick()
        // "Ask for quick unlock automatically" is off: nothing happens until the button.
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("quick unlock").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, quick.asked)
        onNodeWithTag("quick unlock").performClick()
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("quick unlock error").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Authentication was cancelled.").assertExists()
        assertTrue("the key stays", quick.keys.containsKey(file.absolutePath))
    }

    @Test
    fun aChangedMasterKeyTurnsItOff() = runComposeUiTest {
        val file = database()
        val quick = FakeQuickUnlock().apply { keys[file.absolutePath] = ByteArray(32) { 1 } }
        start(file, quick, autoPrompt = false)
        store.unlocked(store.databases.single(), null, quickUnlock = true)
        state.screen = Screen.Databases
        waitForIdle()
        onNodeWithText("Home").performClick()
        onNodeWithTag("quick unlock").performClick()
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("quick unlock error").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("The master key has changed. Unlock with your password to turn on quick unlock again.").assertExists()
        assertTrue(quick.keys.isEmpty())
        assertFalse(store.databases.single().quickUnlock)
        onNodeWithTag("quick unlock").assertDoesNotExist()
    }

    @Test
    fun withoutTheSystemPromptItSaysHowToInstallIt() = runComposeUiTest {
        val quick = FakeQuickUnlock(QuickUnlock.Availability.NeedsSetup("sudo install -Dm644 x /usr/share/polkit-1/actions/y"))
        start(database(), quick)
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("quick unlock command").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("quick unlock command").assertTextEquals("sudo install -Dm644 x /usr/share/polkit-1/actions/y")
        unlockWithPassword(quickUnlock = true)
        assertTrue("nothing kept without the prompt", quick.keys.isEmpty())
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun turningItOffForgetsTheKey() = runComposeUiTest {
        val file = database()
        val quick = FakeQuickUnlock().apply { keys[file.absolutePath] = key.rawKey }
        start(file, quick, autoPrompt = false)
        store.unlocked(store.databases.single(), null, quickUnlock = true)
        state.screen = Screen.Databases
        waitForIdle()
        onNodeWithText("Home").performClick()
        unlockWithPassword(quickUnlock = true) // a click turns the switch off
        assertTrue(quick.keys.isEmpty())
        assertFalse(store.databases.single().quickUnlock)
        onNodeWithText("Lock").performClick()
    }
}
