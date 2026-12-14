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
import io.github.soloincode.savekey.desktop.data.WebsiteIconFetcher
import io.github.soloincode.savekey.desktop.data.WebsiteIconStore
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.util.Locale
import java.util.concurrent.Executors

/** Website icons: shown only while the setting is on; custom icons and cards keep theirs. */
@OptIn(ExperimentalTestApi::class)
class WebsiteIconsUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()
    private val windowThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val key = CompositeKey.of("secret", null)
    private val clipboard = FakeClipboard()
    private val asked = mutableListOf<String>()
    private val http = WebsiteIconFetcher.Http { url ->
        asked += url.toString()
        if (url.toString() == "https://netflix.com/favicon.ico") WebsiteIconFetcher.Http.Response(200, null, logo().inputStream())
        else WebsiteIconFetcher.Http.Response(404, null, ByteArray(0).inputStream())
    }

    private fun logo(): ByteArray {
        val surface = org.jetbrains.skia.Surface.makeRasterN32Premul(64, 64)
        surface.canvas.clear(0xFFE50914.toInt())
        return surface.makeImageSnapshot().encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes
    }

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
        e.title = "Netflix"
        e.url = "https://www.netflix.com/login"
        val local = db.createEntry(db.root)
        local.title = "Router"
        local.url = "http://192.168.1.1"
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, key)) }
    }

    private fun ComposeUiTest.opened(file: File): AppState {
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(file)!!
        val window = CoroutineScope(windowThread)
        val state = AppState(store, SecureClipboard(window, clipboard), DatabaseSaver(window, backups = tmp.newFolder("backups")),
            AppSettings(tmp.newFolder("settings")), window, WebsiteIconStore(window, File(tmp.root, "icons"), WebsiteIconFetcher(http)),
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
    fun logosOnlyWhileTheSettingIsOn() = runComposeUiTest {
        val state = opened(database())
        onNodeWithText("Netflix").assertExists()
        onAllNodesWithTag("website icon", useUnmergedTree = true).assertCountEquals(0)
        assertTrue("nothing is downloaded while the setting is off", asked.isEmpty())

        state.settings.changeShowWebsiteIcons(true)
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("website icon", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        // Only Netflix: the router's private address is never contacted.
        onAllNodesWithTag("website icon", useUnmergedTree = true).assertCountEquals(1)
        assertTrue(asked.none { "192.168" in it })
        assertTrue(asked.all { it.startsWith("https://") })

        // Its details show the logo too.
        onNodeWithText("Netflix").performClick()
        onAllNodesWithTag("website icon", useUnmergedTree = true).assertCountEquals(2)

        state.settings.changeShowWebsiteIcons(false)
        waitForIdle()
        onAllNodesWithTag("website icon", useUnmergedTree = true).assertCountEquals(0)
        onNodeWithText("Lock").performClick()
    }

    @Test
    fun settingsOfferDeletingTheLogos() = runComposeUiTest {
        val state = opened(database())
        state.settings.changeShowWebsiteIcons(true)
        waitUntil(timeoutMillis = 10_000) { File(tmp.root, "icons/netflix.com.full.png").isFile }
        onNodeWithText("Settings").performClick()
        onNodeWithText("Website icons").performScrollTo().assertExists()
        onNodeWithTag("delete icons").performScrollTo().performClick()
        assertFalse(File(tmp.root, "icons").exists())
        onNodeWithText("Show website icons").performScrollTo().performClick()
        onNodeWithTag("delete icons").assertDoesNotExist()
        assertFalse(state.settings.showWebsiteIcons)
    }
}
