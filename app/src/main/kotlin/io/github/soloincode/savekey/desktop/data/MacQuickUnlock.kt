// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.desktop.data.QuickUnlock.Availability
import java.io.File
import java.security.MessageDigest
import java.util.Base64

/**
 * macOS: Touch ID, or the Mac's own password where there is none, through LocalAuthentication
 * (`osascript`'s JavaScript bridge), and the key in the login keychain through `security`. Both
 * come with every Mac: no third-party code. The key goes to `security` on standard input (its
 * interactive mode), never on a command line.
 */
class MacQuickUnlock(
    private val commands: QuickUnlock.Commands = QuickUnlock.Commands.System,
    /** The keychain file; null for the login keychain. Tests use their own. */
    private val keychain: String? = null,
) : QuickUnlock {

    private fun jxa(script: String, interactive: Boolean = false): String? {
        val (code, output) = commands.run(listOf("osascript", "-l", "JavaScript", "-e", script), null, interactive) ?: return null
        return String(output, Charsets.UTF_8).trim().takeIf { code == 0 }
    }

    override fun availability(): Availability =
        if (jxa("ObjC.import('LocalAuthentication'); \$.LAContext.alloc.init.canEvaluatePolicyError($POLICY, null) ? 'yes' : 'no'") == "yes") {
            Availability.Ready
        } else {
            Availability.Unsupported
        }

    override fun store(path: String, rawKey: ByteArray): Boolean {
        val b64 = Base64.getEncoder().encodeToString(rawKey)
        val line = "add-generic-password -U -s \"$SERVICE\" -a ${account(path)} -l \"SaveKey: ${label(path)}\" -w $b64${keychainArg()}\n"
        val input = line.toByteArray(Charsets.UTF_8)
        commands.run(listOf("security", "-i"), input, false)
        input.fill(0)
        // `security -i` answers 0 whatever its commands did: check that the key is there.
        val back = load(path)
        val ok = back != null && back.contentEquals(rawKey)
        back?.fill(0)
        return ok
    }

    override fun authenticate(reason: String): QuickUnlock.Result {
        // macOS shows "<app> is trying to <reason>."
        val text = jsString(reason.ifBlank { "unlock a SaveKey database" }.replaceFirstChar { it.lowercase() })
        val script = "ObjC.import('LocalAuthentication'); ObjC.import('Foundation'); " +
            "var ctx = \$.LAContext.alloc.init; var done = false; var answer = 'fail'; " +
            "ctx.evaluatePolicyLocalizedReasonReply($POLICY, $text, function (ok, error) { " +
            "answer = ok ? 'ok' : ((error && [-2, -4, -9].indexOf(error.code) >= 0) ? 'cancel' : 'fail'); done = true; }); " +
            "while (!done) { \$.NSRunLoop.currentRunLoop.runUntilDate(\$.NSDate.dateWithTimeIntervalSinceNow(0.1)); } answer"
        return when (jxa(script, interactive = true)) {
            "ok" -> QuickUnlock.Result.OK
            // The person cancelled (-2), the system did (-4), or the app was left (-9).
            "cancel" -> QuickUnlock.Result.CANCELLED
            else -> QuickUnlock.Result.FAILED
        }
    }

    override fun load(path: String): ByteArray? {
        val (code, output) = commands.run(
            listOf("security", "find-generic-password", "-s", SERVICE, "-a", account(path), "-w") + listOfNotNull(keychain), null, false,
        ) ?: return null
        if (code != 0) return null
        val text = String(output, Charsets.US_ASCII).trim()
        output.fill(0)
        return runCatching { Base64.getDecoder().decode(text) }.getOrNull()?.takeIf { it.size == 32 }
    }

    override fun delete(path: String) {
        commands.run(listOf("security", "delete-generic-password", "-s", SERVICE, "-a", account(path)) + listOfNotNull(keychain), null, false)
    }

    private fun keychainArg() = keychain?.let { " \"$it\"" } ?: ""

    /** The database's path, hashed: safe in `security`'s command line, and the same for the same file. */
    private fun account(path: String): String =
        MessageDigest.getInstance("SHA-256").digest(File(path).absolutePath.toByteArray()).joinToString("") { "%02x".format(it) }

    /** The file's name, for Keychain Access, without characters `security -i` would misread. */
    private fun label(path: String) = File(path).name.filter { it != '"' && it != '\\' && it >= ' ' }

    private fun jsString(s: String) = buildString {
        append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c < ' ' -> append(' ')
            else -> append(c)
        }
        append('"')
    }

    companion object {
        const val SERVICE = "io.github.soloincode.SaveKey quick unlock"

        /** LAPolicyDeviceOwnerAuthentication: Touch ID, or the Mac's password. */
        private const val POLICY = 2
    }
}
