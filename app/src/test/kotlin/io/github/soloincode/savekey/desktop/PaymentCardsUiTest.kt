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
import io.github.soloincode.savekey.core.CardExpiry
import io.github.soloincode.savekey.core.PaymentCard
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

/** Payment cards: made in the Banking folder, shown as a card, edited with the card editor. */
@OptIn(ExperimentalTestApi::class)
class PaymentCardsUiTest {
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
    fun newCardFromTheTopGroupGoesIntoBanking() = runComposeUiTest {
        val file = database()
        val state = opened(file)

        onNodeWithText("New card (in Banking)").performClick()
        onNodeWithText("New card").assertExists()
        onNodeWithText("Saved in “Banking”").performScrollTo().assertExists()
        onNodeWithTag("save").assertIsNotEnabled()
        onNodeWithTag("edit card number").performScrollTo().performTextReplacement("4111111111111111")
        onNodeWithTag("edit card number").assertTextEquals("Card number", "4111 1111 1111 1111")
        onNodeWithTag("number valid").assertExists()
        onNodeWithTag("edit card holder").performTextReplacement("Ada Lovelace")
        onNodeWithTag("expiry month").performClick()
        onNodeWithTag("expiry month 08").performClick()
        onNodeWithTag("expiry year").performClick()
        onNodeWithTag("expiry year 2030").performScrollTo().performClick()
        onNodeWithTag("edit cvv").performTextReplacement("123")
        onNodeWithTag("save").performClick()
        saved(state)

        val entry = reopen(file).root.groups.single { it.name == "Banking" }.entries.single()
        assertEquals("Visa •••• 1111", entry.title)
        assertEquals("4111111111111111", entry.field("Number")!!.value)
        assertEquals("Ada Lovelace", entry.field("Holder")!!.value)
        assertEquals("123", entry.field("CVV")!!.value)
        assertEquals(PaymentCard.from(entry)!!.expiry, CardExpiry.of(8, 2030))

        // Shown in Banking, as a card: the number hidden but its last group until the card is clicked.
        onNodeWithText("Visa •••• 1111 · 08/30").assertExists()
        onNodeWithTag("card number shown", useUnmergedTree = true).assertTextEquals("•••• •••• •••• 1111")
        onNodeWithTag("card picture").performClick()
        onNodeWithTag("card number shown", useUnmergedTree = true).assertTextEquals("4111 1111 1111 1111")
        onNodeWithTag("copy Card number").performClick()
        waitUntil(timeoutMillis = 5000) { clipboard.text == "4111111111111111" }
        // The card's fields aren't listed again as custom fields.
        onNodeWithText("Fields").assertDoesNotExist()
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun editingACardKeepsItsFields() = runComposeUiTest {
        val file = database()
        val state = opened(file)
        onNodeWithText("Banking").performClick()
        // In Banking, cards come first.
        onNodeWithText("New card").performClick()
        onNodeWithTag("edit card name").performTextReplacement("Bank card")
        onNodeWithTag("edit card number").performTextReplacement("5555555555554440")
        onNodeWithTag("number invalid").assertExists()
        onNodeWithTag("edit card number").performTextReplacement("5555555555554444")
        onNodeWithTag("save").performClick()
        saved(state)

        onNodeWithTag("edit entry").performClick()
        onNodeWithText("Edit card").assertExists()
        onNodeWithTag("edit card holder").performTextReplacement("B. Holder")
        onNodeWithTag("save").performClick()
        saved(state)
        val entry = reopen(file).root.groups.single { it.name == "Banking" }.entries.single()
        assertEquals("Bank card", entry.title)
        assertEquals("B. Holder", entry.field("Holder")!!.value)
        assertEquals("Mastercard", entry.field("Brand")!!.value)
        assertEquals(1, entry.history.size)

        // "Edit all fields": the ordinary editor, with the card's fields.
        onNodeWithTag("edit all fields").performClick()
        onNodeWithText("Edit entry").assertExists()
        onNodeWithText("Cancel").performClick()
        onNodeWithText("Lock").performClick()
    }
}
