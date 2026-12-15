// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Quick unlock, as Face ID on iPhone and fingerprint on Android: after one unlock with the master
 * password, the database's master key (the 32-byte composite key, never the password) is kept by
 * the system, and the system's own authentication is asked for before SaveKey uses it.
 * Slow (it waits for the person): call it off the UI thread.
 */
interface QuickUnlock {
    sealed interface Availability {
        /** Ready to use. */
        data object Ready : Availability

        /** Possible after one step the person does (installing the system prompt): [command] does it. */
        data class NeedsSetup(val command: String) : Availability

        /** Not on this computer (no keyring, or another operating system for now). */
        data object Unsupported : Availability
    }

    enum class Result { OK, CANCELLED, FAILED }

    fun availability(): Availability

    /** Keeps [rawKey] for the database at [path]; false if the keyring refused. */
    fun store(path: String, rawKey: ByteArray): Boolean

    /** Asks for the system's authentication. [reason] is shown in the system's prompt where it has room for one. */
    fun authenticate(reason: String = ""): Result

    /** The key kept for [path], or null (none, or the keyring is unavailable). Call only after [authenticate]. */
    fun load(path: String): ByteArray?

    fun delete(path: String)

    /** Runs a command: its exit code and standard output, or null if it isn't installed. */
    fun interface Commands {
        fun run(command: List<String>, input: ByteArray?, interactive: Boolean): Pair<Int, ByteArray>?

        object System : Commands {
            override fun run(command: List<String>, input: ByteArray?, interactive: Boolean): Pair<Int, ByteArray>? {
                val process = try {
                    ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
                } catch (_: java.io.IOException) {
                    return null
                }
                process.outputStream.use { out -> input?.let(out::write) }
                val output = process.inputStream.readAllBytes()
                // The system prompt waits for the person; the keyring answers at once.
                if (!process.waitFor(if (interactive) 600 else 20, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    return -1 to ByteArray(0)
                }
                return process.exitValue() to output
            }
        }
    }

    companion object {
        /**
         * This computer's quick unlock: the keyring and polkit on Linux, Windows Hello on Windows,
         * Touch ID (or the Mac's password) on macOS.
         */
        fun forThisComputer(): QuickUnlock {
            val os = java.lang.System.getProperty("os.name").lowercase()
            return when {
                // The Flatpak has no secret-tool or pkcheck: the same keyring and polkit, over D-Bus.
                os.startsWith("linux") -> if (DBusQuickUnlock.inFlatpak) DBusQuickUnlock() else LinuxQuickUnlock()
                os.startsWith("windows") -> WindowsQuickUnlock()
                os.startsWith("mac") -> MacQuickUnlock()
                else -> None
            }
        }
    }

    /** No quick unlock. */
    object None : QuickUnlock {
        override fun availability() = Availability.Unsupported
        override fun store(path: String, rawKey: ByteArray) = false
        override fun authenticate(reason: String) = Result.FAILED
        override fun load(path: String): ByteArray? = null
        override fun delete(path: String) {}
    }
}

/**
 * Linux: the key in the Secret Service keyring (GNOME Keyring, KWallet), through `secret-tool`;
 * the system's authentication through polkit (`pkcheck`), with SaveKey's action
 * io.github.soloincode.SaveKey.unlock (auth_self: the person's own password, or fingerprint
 * where the system offers it, every time). No third-party code: both tools come with the desktop.
 */
class LinuxQuickUnlock(
    private val commands: QuickUnlock.Commands = QuickUnlock.Commands.System,
    /** The policy file shipped in the app folder, for the setup command. */
    private val policyFile: File? = defaultPolicyFile(),
) : QuickUnlock {
    override fun availability(): QuickUnlock.Availability {
        // secret-tool --help exits 2 but proves it is there; without it there is no keyring to use.
        commands.run(listOf("secret-tool", "--help"), null, false) ?: return QuickUnlock.Availability.Unsupported
        val (code, _) = commands.run(listOf("pkaction", "--action-id", ACTION), null, false) ?: return QuickUnlock.Availability.Unsupported
        if (code == 0) return QuickUnlock.Availability.Ready
        val source = policyFile?.absolutePath ?: "io.github.soloincode.SaveKey.policy"
        return QuickUnlock.Availability.NeedsSetup("sudo install -Dm644 '$source' /usr/share/polkit-1/actions/$POLICY_NAME")
    }

    override fun store(path: String, rawKey: ByteArray): Boolean {
        val label = "SaveKey: ${File(path).name}"
        val secret = Base64.getEncoder().encode(rawKey)
        val result = commands.run(listOf("secret-tool", "store", "--label", label) + attributes(path), secret, false)
        secret.fill(0)
        return result?.first == 0
    }

    override fun authenticate(reason: String): QuickUnlock.Result {
        // polkit shows the policy's own message, translated in the policy file.
        val pid = ProcessHandle.current().pid().toString()
        val (code, _) = commands.run(listOf("pkcheck", "--action-id", ACTION, "--process", pid, "--allow-user-interaction"), null, true)
            ?: return QuickUnlock.Result.FAILED
        return when (code) {
            0 -> QuickUnlock.Result.OK
            3 -> QuickUnlock.Result.CANCELLED // the person closed the prompt
            else -> QuickUnlock.Result.FAILED
        }
    }

    override fun load(path: String): ByteArray? {
        val (code, output) = commands.run(listOf("secret-tool", "lookup") + attributes(path), null, false) ?: return null
        if (code != 0) return null
        val text = String(output, Charsets.US_ASCII).trim()
        output.fill(0)
        return runCatching { Base64.getDecoder().decode(text) }.getOrNull()?.takeIf { it.size == 32 }
    }

    override fun delete(path: String) {
        commands.run(listOf("secret-tool", "clear") + attributes(path), null, false)
    }

    private fun attributes(path: String) = listOf("application", APP_ID, "database", File(path).absolutePath)

    companion object {
        const val ACTION = "io.github.soloincode.SaveKey.unlock"
        const val APP_ID = "io.github.soloincode.SaveKey"
        const val POLICY_NAME = "io.github.soloincode.SaveKey.policy"

        /** Next to the app's launcher (bin/SaveKey): lib/app/io.github.soloincode.SaveKey.policy. */
        fun defaultPolicyFile(): File? =
            System.getProperty("jpackage.app-path")?.let { File(it).absoluteFile.parentFile?.parentFile }
                ?.let { File(it, "lib/app/$POLICY_NAME") }?.takeIf { it.isFile }
    }
}
