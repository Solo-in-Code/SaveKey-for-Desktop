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
import io.github.soloincode.savekey.desktop.data.AutoTyper
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence
import io.github.soloincode.savekey.core.XNode
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.input.key.Key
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

/** Auto-type from an entry, with a pretend desktop. */
@OptIn(ExperimentalTestApi::class)
class AutoTypeUiTest {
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
        db.createEntry(db.root).apply { title = "Mail"; userName = "ada"; password = "s3cret" }
        db.createEntry(db.root).apply {
            title = "Bank"
            autoType = XNode("AutoType", children = listOf(XNode("Enabled", "False")))
        }
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, key)) }
    }

    private class FakeTyper(
        var answer: AutoTyper.Result = AutoTyper.Result.OK,
        var typedAnswer: AutoTyper.Result = AutoTyper.Result.OK,
        override val hidesSaveKey: Boolean = false,
    ) : AutoTyper {
        val typed = mutableListOf<List<AutoTypeSequence.Action>>()
        override fun isAvailable() = true
        override fun prepare() = answer
        override fun type(actions: List<AutoTypeSequence.Action>): AutoTyper.Result { typed += actions; return typedAnswer }
    }

    private fun ComposeUiTest.opened(typer: AutoTyper): AppState {
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(database())!!
        val window = CoroutineScope(windowThread)
        val state = AppState(store, SecureClipboard(window, clipboard), DatabaseSaver(window, backups = tmp.newFolder("backups")),
            AppSettings(tmp.newFolder("settings")), window, quickUnlock = QuickUnlock.None, autoTyper = typer)
        setContent { App(state) }
        onNodeWithText("Home").performClick()
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 20_000) { state.screen is Screen.Open }
        return state
    }

    @Test
    fun typesTheEntryAfterGettingOutOfTheWay() = runComposeUiTest {
        val typer = FakeTyper()
        val state = opened(typer)
        var minimized = 0
        state.minimizeWindow = { minimized++ }
        onNodeWithText("Mail").performClick()
        onNodeWithTag("auto-type").performClick()
        waitUntil(timeoutMillis = 20_000) { typer.typed.isNotEmpty() }
        assertEquals(1, minimized)
        assertEquals(
            listOf(AutoTypeSequence.Action.Text("ada"), AutoTypeSequence.Action.Key(AutoTypeSequence.SpecialKey.TAB),
                AutoTypeSequence.Action.Text("s3cret"), AutoTypeSequence.Action.Key(AutoTypeSequence.SpecialKey.ENTER)),
            typer.typed.single(),
        )

        // Ctrl+Shift+V does the same.
        assertTrue(state.shortcuts!!(press(Key.V, shift = true)))
        waitUntil(timeoutMillis = 20_000) { typer.typed.size == 2 }

        // Off for this entry: no button.
        onNodeWithText("Bank").performClick()
        onNodeWithTag("auto-type").assertDoesNotExist()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun fillsTheUsernameOrThePasswordAloneForTwoPageLogins() = runComposeUiTest {
        // Google asks for the username on one page and the password on the next: each alone, and
        // Enter after it only when Settings says so (off by default).
        val typer = FakeTyper()
        val state = opened(typer)
        state.minimizeWindow = {}
        assertEquals(false, state.settings.enterAfterFillOne)
        onNodeWithText("Mail").performClick()
        onNodeWithTag("fill username").performClick()
        waitUntil(timeoutMillis = 20_000) { typer.typed.size == 1 }
        onNodeWithTag("fill password").performClick()
        waitUntil(timeoutMillis = 20_000) { typer.typed.size == 2 }
        assertEquals(listOf(AutoTypeSequence.Action.Text("ada")), typer.typed[0])
        assertEquals(listOf(AutoTypeSequence.Action.Text("s3cret")), typer.typed[1])
        state.settings.changeEnterAfterFillOne(true)
        onNodeWithTag("fill username").performClick()
        waitUntil(timeoutMillis = 20_000) { typer.typed.size == 3 }
        onNodeWithTag("fill password").performClick()
        waitUntil(timeoutMillis = 20_000) { typer.typed.size == 4 }
        val enter = AutoTypeSequence.Action.Key(AutoTypeSequence.SpecialKey.ENTER)
        assertEquals(listOf(AutoTypeSequence.Action.Text("ada"), enter), typer.typed[2])
        assertEquals(listOf(AutoTypeSequence.Action.Text("s3cret"), enter), typer.typed[3])
        state.settings.changeEnterAfterFillOne(false)
        // Off for this entry: neither button.
        onNodeWithText("Bank").performClick()
        onNodeWithTag("fill username").assertDoesNotExist()
        onNodeWithTag("fill password").assertDoesNotExist()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun saysWhenTheDesktopSaidNo() = runComposeUiTest {
        val typer = FakeTyper(AutoTyper.Result.NOT_ALLOWED)
        val state = opened(typer)
        var minimized = 0
        state.minimizeWindow = { minimized++ }
        onNodeWithText("Mail").performClick()
        onNodeWithTag("auto-type").performClick()
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("ok").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Auto-type needs the desktop’s permission to use the keyboard, and it wasn’t given. Try again to be asked again.")
            .assertExists()
        assertEquals("nothing typed, the window stays", 0, minimized)
        assertTrue(typer.typed.isEmpty())
        onNodeWithTag("ok").performClick()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun aTyperThatHidesSaveKeyItselfLeavesTheWindowAlone() = runComposeUiTest {
        // macOS: SaveKey's helper hides SaveKey (a minimized window would leave SaveKey in front).
        val typer = FakeTyper(typedAnswer = AutoTyper.Result.STOPPED, hidesSaveKey = true)
        val state = opened(typer)
        var minimized = 0
        var broughtBack = 0
        state.minimizeWindow = { minimized++ }
        state.bringToFront = { broughtBack++ }
        onNodeWithText("Mail").performClick()
        onNodeWithTag("auto-type").performClick()
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("ok").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, minimized)
        assertEquals(1, typer.typed.size)
        // It stopped when the app being filled into left the front: SaveKey comes back and says so.
        assertEquals(1, broughtBack)
        onNodeWithText("Auto-type stopped: the app you fill into has to stay in front while SaveKey types. " +
            "If macOS asked whether SaveKey may control it, allow that, then try again.").assertExists()
        onNodeWithTag("ok").performClick()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun noButtonWhereTheDesktopCantType() = runComposeUiTest {
        opened(AutoTyper.None)
        onNodeWithText("Mail").performClick()
        onNodeWithTag("edit entry").assertExists()
        onNodeWithTag("auto-type").assertDoesNotExist()
        onNodeWithText("Lock").performClick()
    }
}
