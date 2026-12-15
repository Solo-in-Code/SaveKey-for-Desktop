// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64

/**
 * Windows: Windows Hello (face, fingerprint or PIN) through `UserConsentVerifier`, and the key kept
 * in a file encrypted for this Windows user by DPAPI (`ProtectedData`, the user's own key, as the
 * keyring keeps it on Linux). Both are reached through Windows PowerShell 5.1, which every Windows
 * 10 and 11 has: no third-party code. The key goes to PowerShell on standard input, never on its
 * command line.
 */
class WindowsQuickUnlock(
    private val commands: QuickUnlock.Commands = QuickUnlock.Commands.System,
    /** One encrypted file per database, named by a hash of its path. */
    private val dir: File = File(System.getenv("LOCALAPPDATA") ?: (System.getProperty("user.home") + "\\AppData\\Local"), "SaveKey\\QuickUnlock"),
) : QuickUnlock {

    /** Runs [script] in Windows PowerShell, read from standard input: its output, trimmed, or null if it failed. */
    private fun powershell(script: String, interactive: Boolean = false): String? {
        val input = (script + "\r\n").toByteArray(Charsets.UTF_8)
        val result = commands.run(POWERSHELL, input, interactive)
        input.fill(0)
        val (code, output) = result ?: return null
        val text = String(output, Charsets.UTF_8).trim()
        output.fill(0)
        return text.takeIf { code == 0 }
    }

    override fun availability(): QuickUnlock.Availability =
        if (powershell(AWAIT + VERIFIER + "Await ([$UCV]::CheckAvailabilityAsync()) ([${UCV}Availability])")?.lines()?.lastOrNull()?.trim() == "Available") {
            QuickUnlock.Availability.Ready
        } else {
            // No camera, fingerprint reader or PIN set up for Windows Hello: nothing to ask with.
            QuickUnlock.Availability.Unsupported
        }

    override fun store(path: String, rawKey: ByteArray): Boolean {
        val b64 = Base64.getEncoder().encodeToString(rawKey)
        val protected = powershell(
            "Add-Type -AssemblyName System.Security; " +
                "\$p = [Security.Cryptography.ProtectedData]::Protect([Convert]::FromBase64String('$b64'), $ENTROPY, 'CurrentUser'); " +
                "[Convert]::ToBase64String(\$p)",
        ) ?: return false
        return try {
            dir.mkdirs()
            val file = file(path)
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeText(protected.lines().last().trim())
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
            file.isFile
        } catch (_: IOException) {
            false
        }
    }

    override fun authenticate(reason: String): QuickUnlock.Result {
        val text = reason.ifBlank { "SaveKey" }.replace("'", "''").replace("\r", " ").replace("\n", " ")
        val answer = powershell(AWAIT + VERIFIER + "Await ([$UCV]::RequestVerificationAsync('$text')) ([Windows.Security.Credentials.UI.UserConsentVerificationResult])", interactive = true)
            ?.lines()?.lastOrNull()?.trim()
        return when (answer) {
            "Verified" -> QuickUnlock.Result.OK
            "Canceled" -> QuickUnlock.Result.CANCELLED
            else -> QuickUnlock.Result.FAILED
        }
    }

    override fun load(path: String): ByteArray? {
        val stored = try {
            file(path).takeIf { it.isFile }?.readText()?.trim()
        } catch (_: IOException) {
            null
        } ?: return null
        if (stored.any { !(it.isLetterOrDigit() || it == '+' || it == '/' || it == '=') }) return null
        val text = powershell(
            "Add-Type -AssemblyName System.Security; " +
                "\$k = [Security.Cryptography.ProtectedData]::Unprotect([Convert]::FromBase64String('$stored'), $ENTROPY, 'CurrentUser'); " +
                "[Convert]::ToBase64String(\$k)",
        ) ?: return null
        return runCatching { Base64.getDecoder().decode(text.lines().last().trim()) }.getOrNull()?.takeIf { it.size == 32 }
    }

    override fun delete(path: String) {
        file(path).delete()
    }

    private fun file(path: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(File(path).absolutePath.lowercase().toByteArray())
        return File(dir, hash.joinToString("") { "%02x".format(it) } + ".key")
    }

    companion object {
        /** Windows PowerShell (5.1, the one that can use Windows Runtime types), reading its script from standard input. */
        val POWERSHELL = listOf("powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", "-")

        private const val UCV = "Windows.Security.Credentials.UI.UserConsentVerifier"

        /** Ties the encrypted key to SaveKey: another program's DPAPI call without it can't decrypt it. */
        private const val ENTROPY = "([Text.Encoding]::UTF8.GetBytes('io.github.soloincode.SaveKey quick unlock'))"

        /** Waits for a Windows Runtime operation (PowerShell 5.1 has no await): `Await <operation> <result type>`. */
        private const val AWAIT = "Add-Type -AssemblyName System.Runtime.WindowsRuntime; " +
            "\$asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { \$_.Name -eq 'AsTask' -and \$_.GetParameters().Count -eq 1 -and \$_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' } | Select-Object -First 1; " +
            "function Await(\$op, \$type) { \$t = \$asTask.MakeGenericMethod(\$type).Invoke(\$null, @(\$op)); \$null = \$t.Wait(-1); \$t.Result }; "

        private const val VERIFIER = "\$null = [$UCV, Windows.Security.Credentials.UI, ContentType = WindowsRuntime]; "
    }
}
