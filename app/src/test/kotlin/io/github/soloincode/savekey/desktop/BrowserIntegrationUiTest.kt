// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import io.github.soloincode.savekey.core.Argon2Variant
import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.core.KdfParameters
import io.github.soloincode.savekey.desktop.browser.BrowserChannel
import io.github.soloincode.savekey.desktop.browser.BrowserHosts
import io.github.soloincode.savekey.desktop.browser.BrowserJson
import io.github.soloincode.savekey.desktop.browser.BrowserSession
import io.github.soloincode.savekey.desktop.browser.NaclBox
import io.github.soloincode.savekey.desktop.data.AppSettings
import io.github.soloincode.savekey.desktop.data.AppState
import io.github.soloincode.savekey.desktop.data.AutoTyper
import io.github.soloincode.savekey.desktop.data.DatabaseSaver
import io.github.soloincode.savekey.desktop.data.DatabaseStore
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import io.github.soloincode.savekey.desktop.data.SaveState
import io.github.soloincode.savekey.desktop.data.Screen
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.util.Base64
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Browser integration from the switch in Settings to a browser filling a login, with a pretend extension. */
@OptIn(ExperimentalTestApi::class)
class BrowserIntegrationUiTest {
    @get:Rule val tmp = TemporaryFolder()
    private val original = Locale.getDefault()
    private val windowThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val key = CompositeKey.of("secret", null)
    private val socketDir = Files.createTempDirectory("sk")
    private val socket = socketDir.resolve("browser.sock")

    @Before
    fun english() = Locale.setDefault(Locale.ENGLISH)

    @After
    fun restore() {
        Locale.setDefault(original)
        windowThread.close()
        socketDir.toFile().deleteRecursively()
    }

    private fun database(): File {
        val fast = DatabaseSettings(kdf = KdfParameters.Argon2(Argon2Variant.ID, ByteArray(32) { 7 }, 1, 1L shl 20, 1))
        val db = Database.create("Home", fast)
        db.createEntry(db.root).apply { title = "Example"; userName = "ada"; password = "pw1"; url = "https://example.com" }
        return tmp.newFile("Home.kdbx").apply { writeBytes(Kdbx.save(db, key)) }
    }

    /** The extension, connected the way the relay connects it. */
    private inner class Extension {
        private val channel = SocketChannel.open(UnixDomainSocketAddress.of(socket))
        private val out = Channels.newOutputStream(channel)
        val received = LinkedBlockingQueue<Map<String, Any?>>()

        /** "database-locked" and "database-unlocked": sent by SaveKey unasked, whenever they happen. */
        val signals = LinkedBlockingQueue<String>()
        private val keys = NaclBox.keyPair()
        val idKey = NaclBox.keyPair().publicKey
        private lateinit var hostKey: ByteArray
        private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)

        init {
            BrowserChannel.writeFrame(out, BrowserJson.write(mapOf("action" to "savekey-hello", "origin" to "keepassxc-browser@keepassxc.org")))
            thread(isDaemon = true) {
                val input = Channels.newInputStream(channel)
                try {
                    while (true) {
                        val m = BrowserJson.objectOrNull(BrowserChannel.readFrame(input) ?: break)!!
                        val action = m["action"] as? String
                        if (action == "database-locked" || action == "database-unlocked") signals.put(action) else received.put(m)
                    }
                } catch (_: Exception) {
                }
            }
        }

        fun next(): Map<String, Any?> = received.poll(20, TimeUnit.SECONDS) ?: error("No answer from SaveKey")
        fun nextSignal(): String = signals.poll(20, TimeUnit.SECONDS) ?: error("No signal from SaveKey")

        fun exchange() {
            BrowserChannel.writeFrame(out, BrowserJson.write(mapOf("action" to "change-public-keys", "publicKey" to b64(keys.publicKey), "nonce" to b64(NaclBox.nonce()))))
            val r = next()
            hostKey = Base64.getDecoder().decode(r["publicKey"] as? String ?: error("Not a key: $r"))
        }

        /** Sends without waiting: the answer may need the user. */
        fun post(action: String, message: Map<String, Any?>, triggerUnlock: Boolean = false): ByteArray {
            val nonce = NaclBox.nonce()
            val box = NaclBox.box(BrowserJson.write(message + ("action" to action)), nonce, hostKey, keys.secretKey)
            val request = mutableMapOf<String, Any?>("action" to action, "message" to b64(box), "nonce" to b64(nonce))
            if (triggerUnlock) request["triggerUnlock"] = "true"
            BrowserChannel.writeFrame(out, BrowserJson.write(request))
            return NaclBox.increment(nonce)
        }

        fun answer(reply: ByteArray): Map<String, Any?> {
            val r = next()
            if (r["errorCode"] != null) return r
            return BrowserJson.objectOrNull(NaclBox.open(Base64.getDecoder().decode(r["message"] as String), reply, hostKey, keys.secretKey)!!)!!
        }

        fun associateMessage() = mapOf("key" to b64(keys.publicKey), "idKey" to b64(idKey))

        fun close() = channel.close()
    }

    private fun ComposeUiTest.start(): AppState {
        val store = DatabaseStore(tmp.newFolder("config"))
        store.add(database())!!
        val window = CoroutineScope(windowThread)
        val home = tmp.newFolder("home").apply { File(this, ".mozilla").mkdirs() }
        val hosts = BrowserHosts(BrowserHosts.Os.LINUX, home, "/opt/SaveKey/bin/SaveKey", File(home, ".config/savekey/browser"), { null })
        val state = AppState(store, SecureClipboard(window, FakeClipboard()), DatabaseSaver(window, backups = tmp.newFolder("backups")),
            AppSettings(tmp.newFolder("settings")), window, quickUnlock = QuickUnlock.None, autoTyper = AutoTyper.None,
            browserHosts = hosts, browserSocket = socket)
        setContent { App(state) }
        return state
    }

    private fun ComposeUiTest.unlock(state: AppState) {
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("password").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("password").performTextInput("secret")
        onNodeWithText("Unlock").performClick()
        waitUntil(timeoutMillis = 20_000) { state.screen is Screen.Open }
    }

    @Test
    fun turnedOnInSettingsThenABrowserConnectsAndFills() = runComposeUiTest {
        val state = start()
        // Off by default: nothing listens.
        assertFalse(Files.exists(socket))
        state.showingSettings = true
        onNodeWithTag("Fill passwords in browsers").performScrollTo().performClick()
        waitUntil(timeoutMillis = 20_000) { state.browser.browsers == listOf("Firefox") }
        onNodeWithTag("browsers set up").performScrollTo().assertTextEquals("Firefox")
        assertTrue(state.settings.browserIntegration)
        assertTrue(Files.exists(socket))
        onNodeWithTag("settings done").performClick()

        // Locked: the extension's unlock request opens the unlock screen.
        val ext = Extension()
        ext.exchange()
        val hashReply = ext.post("get-databasehash", emptyMap(), triggerUnlock = true)
        assertEquals("1", ext.answer(hashReply)["errorCode"])
        waitUntil(timeoutMillis = 20_000) { state.screen is Screen.Unlock }
        unlock(state)
        assertEquals("database-unlocked", ext.nextSignal())

        // Connecting asks here; the name can be changed.
        val reply = ext.post("associate", ext.associateMessage())
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("connection name").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Connect a browser?").assertExists()
        onNodeWithTag("connection name").performTextClearance()
        onNodeWithTag("connection name").performTextInput("Firefox laptop")
        onNodeWithTag("connect browser").performClick()
        assertEquals("Firefox laptop", ext.answer(reply)["id"])
        waitUntil(timeoutMillis = 20_000) { !state.saver.isBusy && state.saver.state == SaveState.Idle }
        assertEquals(Base64.getEncoder().encodeToString(ext.idKey), BrowserSession.connectionKey(state.database!!, "Firefox laptop"))

        // Filling.
        @Suppress("UNCHECKED_CAST")
        val logins = ext.answer(ext.post("get-logins", mapOf("url" to "https://example.com/login")))["entries"] as List<Map<String, Any?>>
        assertEquals(listOf("pw1"), logins.map { it["password"] })

        // Database settings lists the browser, and can disconnect it.
        onNodeWithTag("database settings").performClick()
        onNodeWithTag("connection Firefox laptop").performScrollTo().assertExists()
        onNodeWithTag("remove connection Firefox laptop").performClick()
        waitForIdle()
        assertTrue(BrowserSession.connections(state.database!!).isEmpty())
        assertEquals(0, onAllNodesWithText("Browser connections").fetchSemanticsNodes().size)

        // Locking tells the browser.
        windowThread.executor.execute { state.lock() }
        assertEquals("database-locked", ext.nextSignal())
        ext.close()

        // Turned off: SaveKey stops listening and leaves the browsers.
        windowThread.executor.execute { state.changeBrowserIntegration(false) }
        waitUntil(timeoutMillis = 20_000) { !Files.exists(socket) && state.browser.browsers.isEmpty() }
    }

    @Test
    fun aRefusedBrowserGetsNothing() = runComposeUiTest {
        val state = start()
        windowThread.executor.execute { state.changeBrowserIntegration(true) }
        waitUntil(timeoutMillis = 20_000) { Files.exists(socket) }
        onNodeWithText("Home").performClick()
        unlock(state)
        val ext = Extension()
        ext.exchange()
        val reply = ext.post("associate", ext.associateMessage())
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("refuse browser").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("refuse browser").performClick()
        assertEquals("6", ext.answer(reply)["errorCode"])
        assertTrue(BrowserSession.connections(state.database!!).isEmpty())
        assertEquals("8", ext.answer(ext.post("get-logins", mapOf("url" to "https://example.com")))["errorCode"])
        ext.close()
        windowThread.executor.execute { state.quit() }
    }
}
