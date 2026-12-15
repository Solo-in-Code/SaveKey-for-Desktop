// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.DBusConnection
import io.github.soloincode.savekey.desktop.data.DBusConnection.Variant
import io.github.soloincode.savekey.desktop.data.DBusQuickUnlock
import io.github.soloincode.savekey.desktop.data.LinuxQuickUnlock
import io.github.soloincode.savekey.desktop.data.QuickUnlock
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Quick unlock in the Flatpak: the keyring's Secret Service and polkit over D-Bus. A real GNOME
 * Keyring where one is installed; polkit as the test plays it. Skipped without dbus-daemon.
 */
class DBusQuickUnlockTest {
    @get:Rule val tmp = TemporaryFolder()
    private val processes = mutableListOf<Process>()

    private fun bus(name: String): String {
        val exe = listOf("/usr/bin/dbus-daemon", "/bin/dbus-daemon").map(::File).firstOrNull { it.canExecute() }
        assumeTrue("needs dbus-daemon", exe != null && System.getProperty("os.name").lowercase().startsWith("linux"))
        val config = File(tmp.root, "$name.conf").apply {
            writeText(
                """
                <!DOCTYPE busconfig PUBLIC "-//freedesktop//DTD D-Bus Bus Configuration 1.0//EN"
                 "http://www.freedesktop.org/standards/dbus/1.0/busconfig.dtd">
                <busconfig><type>session</type><listen>unix:path=${tmp.root}/$name</listen>
                <auth>EXTERNAL</auth>
                <policy context="default"><allow send_destination="*" eavesdrop="true"/><allow eavesdrop="true"/><allow own="*"/></policy>
                </busconfig>
                """.trimIndent(),
            )
        }
        val daemon = ProcessBuilder(exe!!.path, "--config-file=${config.path}", "--nofork", "--print-address=1").start()
        processes += daemon
        return daemon.inputStream.bufferedReader().readLine()
    }

    @Before fun linuxOnly() = assumeTrue(System.getProperty("os.name").lowercase().startsWith("linux"))

    @After
    fun stop() = processes.reversed().forEach { it.destroy(); it.waitFor(5, TimeUnit.SECONDS) }

    /** polkit, as the test plays it: [answer] for each CheckAuthorization, which it records. */
    private inner class FakePolkit(address: String, val answer: (List<Any?>) -> List<Any?>?) : AutoCloseable {
        val bus = DBusConnection.connect(address)!!
        val asked = mutableListOf<List<Any?>>()
        private val thread = Thread {
            while (true) {
                val m = try { bus.nextCall(200) } catch (_: InterruptedException) { return@Thread } ?: continue
                synchronized(asked) { asked += m.body }
                val reply = answer(m.body)
                if (reply == null) bus.replyError(m, "org.freedesktop.PolicyKit1.Error.Failed", "Action is not registered")
                else bus.reply(m, "(bba{ss})", listOf(reply))
            }
        }.apply { isDaemon = true }

        init {
            bus.requestName("org.freedesktop.PolicyKit1")
            thread.start()
        }

        override fun close() { thread.interrupt(); bus.close() }
    }

    @Test
    fun polkitIsAskedForSaveKeysActionAsThisConnection() {
        val system = bus("system")
        var dismiss = false
        FakePolkit(system) { body ->
            if (body[1] != LinuxQuickUnlock.ACTION) null
            else if (body[3] == 0L) listOf(false, true, emptyMap<String, String>())
            else if (dismiss) listOf(false, false, mapOf("polkit.dismissed" to "true"))
            else listOf(true, false, emptyMap<String, String>())
        }.use { polkit ->
            var unique = ""
            val quick = DBusQuickUnlock(session = { null }, system = { DBusConnection.connect(system)!!.also { unique = it.uniqueName } }, policyFile = "/x/policy")
            assertEquals(QuickUnlock.Result.OK, quick.authenticate("Unlock"))
            val call = synchronized(polkit.asked) { polkit.asked.last() }
            assertEquals(listOf("system-bus-name", mapOf("name" to Variant("s", unique))), call[0])
            assertEquals(1L, call[3])
            dismiss = true
            assertEquals(QuickUnlock.Result.CANCELLED, quick.authenticate("Unlock"))
        }
    }

    @Test
    fun withoutTheKeyringOrThePolicy() {
        val system = bus("system")
        // No keyring on the session bus: nothing to keep the key in.
        val emptySession = bus("session")
        assertEquals(QuickUnlock.Availability.Unsupported,
            DBusQuickUnlock(session = { DBusConnection.connect(emptySession) }, system = { DBusConnection.connect(system) }).availability())
        FakePolkit(system) { null }.use {
            assertEquals(QuickUnlock.Result.FAILED, DBusQuickUnlock(session = { null }, system = { DBusConnection.connect(system) }).authenticate(""))
        }
    }

    @Test
    fun aRealGnomeKeyringKeepsAndGivesBackTheKey() {
        val keyring = File("/usr/bin/gnome-keyring-daemon")
        assumeTrue("needs gnome-keyring-daemon", keyring.canExecute())
        val session = bus("session")
        val system = bus("system")
        val home = tmp.newFolder("home")
        // A new login keyring, unlocked with the password on standard input, as a login does.
        val daemon = ProcessBuilder(keyring.path, "--foreground", "--components=secrets", "--unlock", "--control-directory=${tmp.root}/kr")
            .also {
                it.environment()["DBUS_SESSION_BUS_ADDRESS"] = session
                it.environment()["HOME"] = home.path
                it.environment()["XDG_DATA_HOME"] = File(home, ".local/share").path
                it.environment()["XDG_RUNTIME_DIR"] = tmp.root.path
            }.redirectErrorStream(true).start()
        processes += daemon
        daemon.outputStream.use { it.write("login-password".toByteArray()) }
        val connect = { DBusConnection.connect(session) }
        // Wait until the keyring answers on the bus.
        val until = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < until) {
            val ok = connect()?.use { bus ->
                runCatching { bus.call("org.freedesktop.secrets", "/org/freedesktop/secrets", "org.freedesktop.Secret.Service", "OpenSession", "sv", listOf("plain", Variant("s", ""))) }.isSuccess
            } ?: false
            if (ok) break
            Thread.sleep(200)
        }

        FakePolkit(system) { body -> if (body[3] == 0L) listOf(false, true, emptyMap<String, String>()) else listOf(true, false, emptyMap<String, String>()) }.use {
            val quick = DBusQuickUnlock(session = connect, system = { DBusConnection.connect(system) })
            assertEquals(QuickUnlock.Availability.Ready, quick.availability())
            val raw = ByteArray(32) { (it * 7).toByte() }
            val path = File(tmp.root, "Home.kdbx").absolutePath
            assertTrue(quick.store(path, raw))
            assertArrayEquals(raw, quick.load(path))
            // Stored again (a new master key): replaced, not added.
            val other = ByteArray(32) { 1 }
            assertTrue(quick.store(path, other))
            assertArrayEquals(other, quick.load(path))
            quick.delete(path)
            assertNull(quick.load(path))
        }
    }
}
