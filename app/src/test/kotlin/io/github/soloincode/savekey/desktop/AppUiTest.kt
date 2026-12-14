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
import io.github.soloincode.savekey.desktop.data.AutoTyper
import io.github.soloincode.savekey.desktop.data.QuickUnlock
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import io.github.soloincode.savekey.core.Base32
import io.github.soloincode.savekey.core.OTPConfig
import java.time.Instant
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextReplacement
import io.github.soloincode.savekey.core.Attachment
import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import androidx.compose.ui.test.performScrollTo
import java.util.Locale
import java.util.concurrent.Executors

/** The whole way through the window: list → unlock → find an entry → copy its password → lock. */
@OptIn(ExperimentalTestApi::class)
class AppUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()

    @Before
    fun english() {
        Locale.setDefault(Locale.ENGLISH)
        TemporaryFiles.override = File(tmp.root, "attachments")
    }

    /** Stands in for the window's thread, which the saver and the clipboard work on. */
    private val windowThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @After
    fun restore() {
        Locale.setDefault(original)
        windowThread.close()
        TemporaryFiles.override = null
    }

    /** A small database that opens quickly (Argon2id with 1 MiB). */
    private fun database(more: (Database) -> Unit = {}): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        val banking = db.root.groups.first { it.name == "Banking" }
        db.createEntry(banking).apply { title = "Bank"; userName = "alice"; password = "correct horse" }
        db.createEntry(db.root).apply { title = "Mail"; userName = "alice@example.org"; password = "m4il" }
        more(db)
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, CompositeKey.of("secret", null))) }
    }

    private fun ComposeUiTest.state(store: DatabaseStore, fake: FakeClipboard = FakeClipboard()): AppState {
        val window = CoroutineScope(windowThread)
        return AppState(store, SecureClipboard(window, fake), DatabaseSaver(window, backups = tmp.newFolder("backups")),
            AppSettings(tmp.newFolder("settings")), window,
            quickUnlock = QuickUnlock.None, autoTyper = AutoTyper.None)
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
        onNodeWithTag("use").performClick()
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
        onNodeWithTag("language").performScrollTo().performClick()
        onNodeWithText("Deutsch").performClick()
        waitForIdle()
        onNodeWithText("Einstellungen").assertExists()
        onNodeWithText("Wie auf dem Computer", substring = true).assertDoesNotExist()

        onNodeWithTag("language").performScrollTo().performClick()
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

    private fun SemanticsNodeInteraction.text() = fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
    private fun SemanticsNodeInteraction.typed() = fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    fun generatorOneTimePasswordAndShortcuts() = runComposeUiTest {
        val store = DatabaseStore(tmp.newFolder("config"))
        val file = database()
        store.add(file)!!
        val fake = FakeClipboard()
        val state = state(store, fake)
        setContent { App(state) }
        unlock(state)

        // A new entry with a generated password.
        onNodeWithText("New entry").performClick()
        onNodeWithTag("edit title").performTextInput("GitHub")
        onNodeWithTag("edit username").performTextClearance()
        onNodeWithTag("edit username").performTextInput("alice")
        onNodeWithTag("generate").performClick()
        onNodeWithTag("regenerate").performClick()
        val generated = onNodeWithTag("generated").text()
        onNodeWithTag("use").performClick()

        // A one-time password from an otpauth:// link pasted into the secret box.
        onNodeWithTag("otp set up").performClick()
        onNodeWithTag("otp secret").performTextInput("otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub")
        assertEquals("GitHub", onNodeWithTag("otp issuer").typed())
        onNodeWithTag("otp save").performClick()
        onNodeWithTag("save").performClick()
        saved(state)

        val entry = reopen(file).root.entries.single { it.title == "GitHub" }
        assertEquals(generated, entry.password)
        assertEquals(20, generated.length)
        val otp = OTPConfig.from(entry)!!
        assertEquals("GitHub", otp.issuer)
        val codes = setOf(otp.code(), otp.code(Instant.now().minusSeconds(30)))
        assertTrue(onNodeWithTag("otp code", useUnmergedTree = true).text().replace(" ", "") in codes)

        // Shortcuts copy what the selected entry holds.
        assertTrue(state.shortcuts!!(press(Key.B)))
        assertEquals("alice", fake.get())
        assertTrue(state.shortcuts!!(press(Key.C)))
        assertEquals(generated, fake.get())
        assertTrue(state.shortcuts!!(press(Key.T)))
        assertTrue(fake.get() in codes + otp.code())
        assertTrue(state.shortcuts!!(press(Key.L)))
        waitUntil(timeoutMillis = 5000) { state.screen == Screen.Databases }
    }

    @Test
    fun changesShowEverywhere() = runComposeUiTest {
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(database())!!
        val state = state(store)
        setContent { App(state) }
        unlock(state)

        // A retitled entry: in the list and in its details.
        onNodeWithText("Mail").performClick()
        onNodeWithTag("edit entry").performClick()
        onNodeWithTag("edit title").performTextReplacement("Mail (work)")
        onNodeWithTag("save").performClick()
        saved(state)
        onAllNodesWithText("Mail (work)").assertCountEquals(2)

        // A renamed group, in the groups list; its notes and search setting kept.
        onNodeWithText("Banking").performClick()
        onNodeWithTag("edit group").performClick()
        onNodeWithTag("name").performTextReplacement("Banking and cards")
        onNodeWithTag("group notes").performTextReplacement("Accounts and cards")
        onNodeWithTag("include in search").performClick()
        onNodeWithText("No").performClick()
        onNodeWithTag("confirm").performClick()
        saved(state)
        onNodeWithText("Banking and cards").assertExists()
        val banking = reopen(File(store.databases.single().path))
            .root.groups.single { it.name == "Banking and cards" }
        assertEquals("Accounts and cards", banking.notes)
        assertEquals(false, banking.enableSearching)
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun iconsAndAttachments() = runComposeUiTest {
        val store = DatabaseStore(tmp.newFolder("config"))
        val file = database { db ->
            db.createEntry(db.root).apply {
                title = "Passport"
                attachments.add(Attachment("scan.pdf", ByteArray(12_400) { 1 }))
                attachments.add(Attachment("photo.jpg", ByteArray(800) { 2 }))
            }
        }
        store.add(file)!!
        val state = state(store)
        setContent { App(state) }
        unlock(state)

        onNodeWithText("Passport").performClick()
        onNodeWithText("scan.pdf").assertExists()
        onNodeWithText("12.4 KB").assertExists()
        onNodeWithText("800 B").assertExists()

        // A standard icon chosen, and one attachment removed.
        onNodeWithTag("edit entry").performClick()
        onNodeWithTag("change icon").performClick()
        onNodeWithTag("icon 19").performClick()
        onNodeWithText("Remove photo.jpg").performScrollTo().performClick()
        onNodeWithTag("save").performClick()
        saved(state)

        val entry = reopen(file).root.entries.single { it.title == "Passport" }
        assertEquals(19, entry.iconID)
        assertEquals(listOf("scan.pdf"), entry.attachments.map { it.name })
        assertEquals(12_400, entry.attachments.single().data.size)
        onNodeWithText("photo.jpg").assertDoesNotExist()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun openReadOnlyIsRemembered() = runComposeUiTest {
        val store = DatabaseStore(tmp.newFolder("config"))
        val file = database()
        store.add(file)!!
        val state = state(store)
        setContent { App(state) }
        val before = file.readBytes()

        onNodeWithText("Home").performClick()
        onNodeWithTag("open read-only").performClick()
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 5000) { state.screen is Screen.Open }
        assertFalse(state.isWritable)
        onNodeWithText("Opened read-only. Changes cannot be saved.").assertExists()
        onNodeWithText("Mail").performClick()
        onNodeWithTag("edit entry").assertDoesNotExist()
        onNodeWithText("New entry").assertDoesNotExist()
        onNodeWithText("Lock").performClick()

        // Next time it opens read-only again.
        unlock(state)
        assertFalse(state.isWritable)
        onNodeWithText("Lock").performClick()
        assertTrue("the file wasn't touched", before.contentEquals(file.readBytes()))
    }

    @Test
    fun hotpNextSavesTheCounter() = runComposeUiTest {
        val store = DatabaseStore(tmp.newFolder("config"))
        val file = database { db ->
            val e = db.createEntry(db.root).apply { title = "Bank token" }
            OTPConfig(Base32.decode("JBSWY3DPEHPK3PXP")!!, kind = OTPConfig.Kind.Hotp(0)).applyTo(e)
        }
        store.add(file)!!
        val state = state(store)
        setContent { App(state) }
        unlock(state)
        onNodeWithText("Bank token").performClick()
        val first = onNodeWithTag("otp code", useUnmergedTree = true).text()
        onNodeWithTag("otp next").performClick()
        saved(state)

        val entry = reopen(file).root.entries.single { it.title == "Bank token" }
        assertEquals(OTPConfig.Kind.Hotp(1), OTPConfig.from(entry)!!.kind)
        assertEquals("the version before is in the history", 1, entry.history.size)
        waitForIdle()
        assertTrue(first != onNodeWithTag("otp code", useUnmergedTree = true).text())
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
