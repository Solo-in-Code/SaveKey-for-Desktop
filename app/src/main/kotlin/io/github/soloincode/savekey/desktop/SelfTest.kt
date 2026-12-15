// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.desktop.browser.BrowserChannel
import io.github.soloincode.savekey.desktop.browser.BrowserHosts
import io.github.soloincode.savekey.desktop.browser.NaclBox
import javax.net.ssl.SSLContext

/**
 * Checks, without a display, that the packaged app and its bundled Java runtime work: the KeePass
 * engine creates, saves and reopens a database (AES-256, Argon2id, XML), Skia's native library
 * finds the system libraries it needs, TLS offers the post-quantum hybrid key exchange used for
 * website icons, and browser integration has X25519 and Unix sockets.
 */
object SelfTest {
    const val PQ_GROUP = "X25519MLKEM768"

    fun run(log: (String) -> Unit): Boolean {
        var ok = true
        fun check(name: String, block: () -> Boolean) {
            val passed = try { block() } catch (e: Exception) { log("  ${e.javaClass.simpleName}: ${e.message}"); false }
            log("${if (passed) "ok  " else "FAIL"} $name")
            if (!passed) ok = false
        }

        check("KeePass database: create, save, reopen") { databaseRoundTrip() }
        check("Skia graphics library loads") { org.jetbrains.skiko.Library.load(); true }
        check("TLS offers $PQ_GROUP") { PQ_GROUP in tlsGroups() }
        check("Browser integration: X25519 boxes and Unix sockets") { browserIntegration() }
        if (System.getProperty("jpackage.app-path") != null) check("Browser integration: the relay, started as a browser starts it") { browserRelay(log) }
        log(if (ok) "Self-test passed." else "Self-test failed.")
        return ok
    }

    fun databaseRoundTrip(): Boolean {
        val key = CompositeKey.of("self-test", null)
        val db = Database.create("Self-test")
        val entry = db.createEntry(db.root)
        entry.title = "Example"
        entry.password = "correct horse battery staple"
        val reopened = Kdbx.open(Kdbx.save(db, key), key)
        return reopened.allEntries.single().password == "correct horse battery staple"
    }

    fun browserIntegration(): Boolean {
        val a = NaclBox.keyPair()
        val b = NaclBox.keyPair()
        val nonce = NaclBox.nonce()
        val opened = NaclBox.open(NaclBox.box("ok".toByteArray(), nonce, b.publicKey, a.secretKey), nonce, a.publicKey, b.secretKey)
        val dir = java.nio.file.Files.createTempDirectory("sk")
        return try {
            val server = BrowserChannel.Server(dir.resolve("s.sock")) { _, _ -> null }
            val started = server.start()
            server.stop()
            started && opened?.decodeToString() == "ok"
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    /**
     * In the packaged app: starts SaveKey's relay the way a browser does (its script; on Windows
     * through cmd.exe and the .bat file, as Chrome and Firefox do) and passes a message through it
     * both ways. `SaveKey --browser-self-test` runs only this, in CI on Linux, Windows and macOS.
     */
    fun browserRelay(log: (String) -> Unit): Boolean {
        val launcher = System.getProperty("jpackage.app-path")
        if (launcher == null) {
            log("  not started from the packaged app")
            return false
        }
        val dir = java.nio.file.Files.createTempDirectory("sk")
        val socket = dir.resolve("b.sock")
        val server = BrowserChannel.Server(socket) { client, body -> "${client.origin} ${body.decodeToString()}".toByteArray() }
        try {
            if (!server.start()) return false
            val os = System.getProperty("os.name").lowercase()
            val hosts = BrowserHosts(
                if (os.startsWith("windows")) BrowserHosts.Os.WINDOWS else if (os.startsWith("mac")) BrowserHosts.Os.MAC else BrowserHosts.Os.LINUX,
                dir.toFile(), launcher, dir.toFile(),
            )
            val script = hosts.writeScript(launcher) ?: return false
            val origin = "chrome-extension://oboonakemofpalcgghocfoadofidjkkk/"
            val command = if (os.startsWith("windows")) listOf("cmd.exe", "/d", "/s", "/c", "\"\"${script.path}\" $origin\"")
                else listOf(script.path, origin)
            val p = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT)
                .also { it.environment()["SAVEKEY_BROWSER_SOCKET"] = socket.toString() }.start()
            BrowserChannel.writeFrame(p.outputStream, "ping".toByteArray())
            var answer: String? = null
            val reader = Thread { answer = try { BrowserChannel.readFrame(p.inputStream)?.decodeToString() } catch (_: java.io.IOException) { null } }
            reader.start()
            reader.join(30_000)
            p.outputStream.close()
            val ended = p.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)
            log("  relay answered ${answer?.let { "\"$it\"" }}, ${if (ended) "ended with ${p.exitValue()}" else "did not end"}")
            if (!ended) p.destroyForcibly()
            return answer == "$origin ping" && ended && p.exitValue() == 0
        } finally {
            server.stop()
            dir.toFile().deleteRecursively()
        }
    }

    /** The key exchange groups the bundled runtime offers by default, most preferred first. */
    fun tlsGroups(): List<String> =
        SSLContext.getDefault().defaultSSLParameters.namedGroups?.toList() ?: emptyList()
}
