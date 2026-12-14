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
import java.time.Duration
import java.time.Instant
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Assert.assertTrue
import java.util.Locale
import java.util.concurrent.Executors

/** The details and the editor as on iPhone: tags, coloured reveal, strength, expiry. */
@OptIn(ExperimentalTestApi::class)
class DetailsParityUiTest {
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

    /** Home.kdbx with the starter groups. */
    private fun database(): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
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
    fun detailsShowTagsStrengthAndColouredPassword() = runComposeUiTest {
        opened(database())
        onNodeWithText("Mail").performClick()
        onNodeWithTag("tag work").assertExists()
        onNodeWithTag("tag mail").assertExists()
        onNodeWithTag("strength Password", useUnmergedTree = true).assertExists()
        onNodeWithTag("shown Password", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Show Password").performClick()
        onNodeWithTag("shown Password", useUnmergedTree = true).assertTextEquals("ab12!?")
        val spans = onNodeWithTag("shown Password", useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsProperties.Text].single().spanStyles
        assertEquals(6, spans.size)
        assertEquals(spans[0].item.color, spans[1].item.color)
        assertTrue(spans[2].item.color != spans[0].item.color)
        assertTrue(spans[4].item.color != spans[2].item.color)
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun editorShowsStrengthAndEditsExpiry() = runComposeUiTest {
        val file = database()
        val state = opened(file)
        onNodeWithText("Mail").performClick()
        onNodeWithTag("edit entry").performClick()
        onNodeWithTag("editor strength", useUnmergedTree = true).assertExists()
        onNodeWithTag("edit password").performTextReplacement("")
        onNodeWithTag("editor strength", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag("edit password").performTextReplacement("correct horse battery staple")

        onNodeWithTag("edit expiry").assertDoesNotExist()
        onNodeWithTag("Expires").performScrollTo().performClick()
        // The date, then the time: kept as they were (six months ahead).
        onNodeWithTag("edit expiry").performScrollTo().performClick()
        onNodeWithTag("expiry date next").performClick()
        onNodeWithTag("expiry time ok").performClick()
        onNodeWithTag("save").performClick()
        saved(state)

        val e = reopen(file).root.entries.single()
        assertEquals("correct horse battery staple", e.password)
        assertTrue(e.times.expires)
        val days = Duration.between(Instant.now(), e.times.expiry).toDays()
        assertTrue("expires in $days days", days in 170..190)
        onNodeWithText("Lock").performClick()
    }
}
