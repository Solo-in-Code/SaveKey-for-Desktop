// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.PasswordGenerator
import io.github.soloincode.savekey.desktop.browser.BrowserChannel
import io.github.soloincode.savekey.desktop.browser.BrowserHosts
import io.github.soloincode.savekey.desktop.browser.BrowserJson
import io.github.soloincode.savekey.desktop.browser.BrowserSession
import io.github.soloincode.savekey.desktop.browser.BrowserVault
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.nio.file.Path
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Browser integration (Settings › Browser integration, off by default): fills passwords in
 * Firefox, Chrome, Edge, Brave and other browsers with the KeePassXC-Browser extension, while
 * SaveKey is open. Turning it on sets SaveKey up in the browsers ([BrowserHosts]) and listens for
 * them ([BrowserChannel.Server]); each browser is connected to a database only once the user
 * agreed, in SaveKey.
 */
class BrowserIntegration(
    private val app: AppState,
    private val scope: CoroutineScope,
    private val hosts: BrowserHosts,
    private val socket: Path = BrowserChannel.socketPath(),
) : BrowserVault {
    /** A browser asks to be connected to the open database: the window asks the user. */
    class PendingConnection(val databaseName: String, val suggestedName: String, val database: Database) {
        internal val answer = CompletableDeferred<String?>()

        /** True if another browser already has this name in the database. */
        fun isTaken(name: String) = BrowserSession.connectionKey(database, name.trim()) != null

        fun connect(name: String) { answer.complete(name.trim().takeIf { it.isNotEmpty() }) }
        fun refuse() { answer.complete(null) }
    }

    enum class Problem {
        /** SaveKey wasn't started from its package (a development build): browsers have nothing to start. */
        NOT_PACKAGED,

        /** Another SaveKey window already serves the browsers. */
        OTHER_INSTANCE,
    }

    var pending by mutableStateOf<PendingConnection?>(null)
        private set

    /** The browsers SaveKey is set up in, by name. */
    var browsers by mutableStateOf<List<String>>(emptyList())
        private set

    /** True if KeePassXC's own browser connection was kept aside while SaveKey's is on. */
    var keptAsideKeePassXc by mutableStateOf(false)
        private set

    var problem by mutableStateOf<Problem?>(null)
        private set

    private val windowContext: CoroutineContext = scope.coroutineContext[ContinuationInterceptor] ?: EmptyCoroutineContext

    private val server = BrowserChannel.Server(socket) { client, frame ->
        val request = BrowserJson.objectOrNull(frame)
        if (request == null) {
            null
        } else {
            val session = client.session as? BrowserSession
                ?: BrowserSession(this) { client.origin }.also { client.session = it }
            runBlocking(windowContext) { session.handle(request) }?.let(BrowserJson::write)
        }
    }

    /** Turns browser integration on or off (the setting), or sets it up again at start. */
    fun apply(on: Boolean) {
        if (!on) {
            server.stop()
            browsers = emptyList()
            problem = null
            scope.launch {
                withContext(Dispatchers.IO) { hosts.uninstall() }
                keptAsideKeePassXc = false
            }
            return
        }
        if (!hosts.canInstall) {
            problem = Problem.NOT_PACKAGED
            return
        }
        problem = if (server.start()) null else Problem.OTHER_INSTANCE
        scope.launch {
            val set = withContext(Dispatchers.IO) { hosts.install() }
            browsers = set.map { it.name }
            keptAsideKeePassXc = withContext(Dispatchers.IO) { hosts.keptAside() }
        }
    }

    /** SaveKey is closing: browsers can't reach it any more (they stay set up for next time). */
    fun close() = server.stop()

    /** Tells connected browsers the database was locked or unlocked, as KeePassXC does. */
    fun databaseChanged(open: Boolean) {
        if (server.isRunning) server.broadcast(BrowserJson.write(mapOf("action" to if (open) "database-unlocked" else "database-locked")))
    }

    // BrowserVault, on the window's thread.

    override val database: Database? get() = app.database
    override val isWritable: Boolean get() = app.isWritable
    override fun commit() = app.commit()
    override fun lock() = app.lock()
    override fun requestUnlock() = app.unlockForBrowser()

    override suspend fun confirmConnection(suggestedName: String): String? {
        val db = app.database ?: return null
        if (pending != null) return null
        val name = (app.screen as? Screen.Open)?.ref?.displayName ?: db.meta.databaseName
        val request = PendingConnection(db.meta.databaseName.ifEmpty { name }, suggestedName, db)
        pending = request
        app.bringToFront()
        return try {
            request.answer.await()
        } finally {
            pending = null
        }
    }

    override fun generatePassword(): String {
        val saved = app.settings.generator.load()
        return if (saved.usesPassphrase) PasswordGenerator.generatePassphrase(saved.passphrase) else PasswordGenerator.generate(saved.password)
    }
}
