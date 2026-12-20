// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.CompositeKey
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.Kdbx
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence
import io.github.soloincode.savekey.desktop.data.AutoTyper
import io.github.soloincode.savekey.desktop.data.MacAutoTyper
import javax.net.ssl.SSLContext

/**
 * Checks, without a display, that the packaged app and its bundled Java runtime work: the KeePass
 * engine creates, saves and reopens a database (AES-256, Argon2id, XML), Skia's native library
 * finds the system libraries it needs, and TLS offers the post-quantum hybrid key exchange used for
 * website icons.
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
        // As when the window opens: Swing's look for this desktop (GTK's on GNOME, or Swing's own where
        // GTK's fails, as in the Flatpak), then a Swing dialog's parts with it.
        check("Swing's look for this desktop") {
            log("     look: ${SwingLook.setUp() ?: "Swing's own (the system's failed)"}")
            // With a display (a desktop, which has fonts): a Swing dialog's parts in that look, and
            // SaveKey's file dialog (AWT's, drawn by GTK on Linux), made but not shown.
            if (!java.awt.GraphicsEnvironment.isHeadless()) {
                javax.swing.JFileChooser()
                java.awt.FileDialog(null as java.awt.Frame?).apply { addNotify(); dispose() }
            }
            true
        }
        check("TLS offers $PQ_GROUP") { PQ_GROUP in tlsGroups() }
        // On a Mac, auto-type's typing helper runs from the app (no keys: it only answers).
        if (System.getProperty("os.name").lowercase().startsWith("mac")) {
            check("Auto-type: the typing helper runs") {
                // It answers: "ok", or that this Mac hasn't let SaveKey type yet.
                MacAutoTyper().type(listOf(AutoTypeSequence.Action.Delay(1))) != AutoTyper.Result.UNAVAILABLE
            }
        }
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

    /** The key exchange groups the bundled runtime offers by default, most preferred first. */
    fun tlsGroups(): List<String> =
        SSLContext.getDefault().defaultSSLParameters.namedGroups?.toList() ?: emptyList()
}
