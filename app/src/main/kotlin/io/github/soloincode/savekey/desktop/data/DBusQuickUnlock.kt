// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.desktop.data.DBusConnection.ObjectPath
import io.github.soloincode.savekey.desktop.data.DBusConnection.Variant
import java.io.File
import java.io.IOException
import java.util.Base64

/**
 * Quick unlock on Linux without `secret-tool` and `pkcheck`, which the Flatpak sandbox doesn't have:
 * the keyring through the Secret Service D-Bus API (org.freedesktop.secrets), and polkit through
 * its D-Bus API on the system bus, with SaveKey's own action. Keys are kept with the same
 * attributes as [LinuxQuickUnlock], so moving between the Flatpak and the Linux package keeps them.
 */
class DBusQuickUnlock(
    private val session: () -> DBusConnection? = DBusConnection::session,
    private val system: () -> DBusConnection? = DBusConnection::system,
    /** The policy file as the computer (outside the sandbox) sees it, for the setup command. */
    private val policyFile: String? = flatpakPolicyFile(),
) : QuickUnlock {

    override fun availability(): QuickUnlock.Availability {
        val keyring = session()?.use { bus -> runCatching { openSession(bus) }.isSuccess } ?: false
        if (!keyring) return QuickUnlock.Availability.Unsupported
        return system()?.use { bus ->
            try {
                // Without asking anyone: an unknown action is an error, a known one just isn't authorized yet.
                checkAuthorization(bus, interactive = false)
                QuickUnlock.Availability.Ready
            } catch (_: DBusConnection.DBusException) {
                QuickUnlock.Availability.NeedsSetup(
                    "sudo install -Dm644 '${policyFile ?: LinuxQuickUnlock.POLICY_NAME}' /usr/share/polkit-1/actions/${LinuxQuickUnlock.POLICY_NAME}",
                )
            } catch (_: IOException) {
                QuickUnlock.Availability.Unsupported
            }
        } ?: QuickUnlock.Availability.Unsupported
    }

    override fun store(path: String, rawKey: ByteArray): Boolean = session()?.use { bus ->
        try {
            val s = openSession(bus)
            val secret = Base64.getEncoder().encode(rawKey)
            val properties = mapOf(
                "org.freedesktop.Secret.Item.Label" to Variant("s", "SaveKey: ${File(path).name}"),
                "org.freedesktop.Secret.Item.Attributes" to Variant("a{ss}", attributes(path)),
            )
            val reply = bus.call(SECRETS, DEFAULT_COLLECTION, COLLECTION, "CreateItem", "a{sv}(oayays)b",
                listOf(properties, listOf(s, emptyList<Byte>(), secret.toList(), "text/plain"), true))
            secret.fill(0)
            val prompt = (reply.body[1] as ObjectPath).path
            prompt == "/" || prompt(bus, prompt)
        } catch (_: IOException) {
            false
        }
    } ?: false

    override fun authenticate(reason: String): QuickUnlock.Result {
        // polkit shows the policy's own message, translated in the policy file.
        val bus = system() ?: return QuickUnlock.Result.FAILED
        return bus.use {
            try {
                val (authorized, _, details) = checkAuthorization(it, interactive = true)
                when {
                    authorized as Boolean -> QuickUnlock.Result.OK
                    (details as Map<*, *>)["polkit.dismissed"] == "true" -> QuickUnlock.Result.CANCELLED
                    else -> QuickUnlock.Result.FAILED
                }
            } catch (_: IOException) {
                QuickUnlock.Result.FAILED
            }
        }
    }

    override fun load(path: String): ByteArray? = session()?.use { bus ->
        try {
            val s = openSession(bus)
            val items = items(bus, path, unlock = true)
            if (items.isEmpty()) return@use null
            @Suppress("UNCHECKED_CAST")
            val secrets = bus.call(SECRETS, SERVICE_PATH, SERVICE, "GetSecrets", "aoo", listOf(items, s)).body[0] as Map<Any?, List<Any?>>
            val value = secrets.values.firstOrNull()?.get(2) as? List<*> ?: return@use null
            val text = ByteArray(value.size) { (value[it] as Byte) }
            val key = runCatching { Base64.getDecoder().decode(String(text, Charsets.US_ASCII).trim()) }.getOrNull()
            text.fill(0)
            key?.takeIf { it.size == 32 }
        } catch (_: IOException) {
            null
        }
    }

    override fun delete(path: String) {
        session()?.use { bus ->
            try {
                for (item in items(bus, path, unlock = false)) {
                    val prompt = (bus.call(SECRETS, item.path, ITEM, "Delete").body[0] as ObjectPath).path
                    if (prompt != "/") prompt(bus, prompt)
                }
            } catch (_: IOException) {
            }
        }
    }

    // The Secret Service.

    /** A session that passes secrets as they are: the bus is private to this user (as secret-tool's "plain"). */
    private fun openSession(bus: DBusConnection): ObjectPath =
        bus.call(SECRETS, SERVICE_PATH, SERVICE, "OpenSession", "sv", listOf("plain", Variant("s", ""))).body[1] as ObjectPath

    /** The items kept for [path]; locked ones are unlocked first (the keyring may ask for its password). */
    private fun items(bus: DBusConnection, path: String, unlock: Boolean): List<ObjectPath> {
        val found = bus.call(SECRETS, SERVICE_PATH, SERVICE, "SearchItems", "a{ss}", listOf(attributes(path))).body
        @Suppress("UNCHECKED_CAST") val unlocked = found[0] as List<ObjectPath>
        @Suppress("UNCHECKED_CAST") val locked = found[1] as List<ObjectPath>
        if (locked.isEmpty() || !unlock) return unlocked + locked
        val reply = bus.call(SECRETS, SERVICE_PATH, SERVICE, "Unlock", "ao", listOf(locked)).body
        @Suppress("UNCHECKED_CAST") val now = reply[0] as List<ObjectPath>
        val prompt = (reply[1] as ObjectPath).path
        return if (prompt == "/" || prompt(bus, prompt)) unlocked + (if (prompt == "/") now else locked) else unlocked
    }

    /** Shows the keyring's own prompt (its password) and waits; true unless dismissed. */
    private fun prompt(bus: DBusConnection, prompt: String): Boolean {
        bus.addMatch("type='signal',interface='$PROMPT',member='Completed',path='$prompt'")
        bus.call(SECRETS, prompt, PROMPT, "Prompt", "s", listOf(""))
        val done = bus.awaitSignal(600_000) { it.member == "Completed" && it.path == prompt } ?: return false
        return done.body.firstOrNull() == false
    }

    // polkit.

    private fun checkAuthorization(bus: DBusConnection, interactive: Boolean): List<Any?> {
        val subject = listOf("system-bus-name", mapOf("name" to Variant("s", bus.uniqueName)))
        return bus.call(POLKIT, "/org/freedesktop/PolicyKit1/Authority", "org.freedesktop.PolicyKit1.Authority", "CheckAuthorization",
            "(sa{sv})sa{ss}us", listOf(subject, LinuxQuickUnlock.ACTION, emptyMap<String, String>(), if (interactive) 1L else 0L, ""),
            timeoutMillis = if (interactive) 600_000 else 25_000).body[0] as List<Any?>
    }

    private fun attributes(path: String) = mapOf("application" to LinuxQuickUnlock.APP_ID, "database" to File(path).absolutePath)

    companion object {
        private const val SECRETS = "org.freedesktop.secrets"
        private const val SERVICE_PATH = "/org/freedesktop/secrets"
        private const val DEFAULT_COLLECTION = "/org/freedesktop/secrets/aliases/default"
        private const val SERVICE = "org.freedesktop.Secret.Service"
        private const val COLLECTION = "org.freedesktop.Secret.Collection"
        private const val ITEM = "org.freedesktop.Secret.Item"
        private const val PROMPT = "org.freedesktop.Secret.Prompt"
        private const val POLKIT = "org.freedesktop.PolicyKit1"

        /** True inside a Flatpak sandbox. */
        val inFlatpak: Boolean get() = File("/.flatpak-info").isFile

        /** The policy file inside SaveKey's Flatpak, by the path the computer sees ([Instance] app-path in /.flatpak-info). */
        fun flatpakPolicyFile(): String? = try {
            File("/.flatpak-info").takeIf { it.isFile }?.readLines()
                ?.firstOrNull { it.startsWith("app-path=") }?.removePrefix("app-path=")?.trim()
                ?.let { "$it/lib/savekey/lib/app/${LinuxQuickUnlock.POLICY_NAME}" }
        } catch (_: IOException) {
            null
        }
    }
}
