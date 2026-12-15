// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey
import java.io.File

/**
 * Windows: types with `SendInput`, as KeePass and KeePassXC do. Characters go as Unicode
 * (KEYEVENTF_UNICODE), so they come out whatever the keyboard layout; special keys and chords as
 * virtual keys. Reached through Windows PowerShell 5.1, which compiles a small C# class with the
 * .NET Framework every Windows 10 and 11 has: no third-party code. The script, with what is typed,
 * goes to PowerShell on standard input, never on its command line. Windows asks no permission;
 * it only refuses to type into programs running as administrator.
 */
class WindowsAutoTyper(
    private val commands: QuickUnlock.Commands = QuickUnlock.Commands.System,
    private val powershell: File = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\WindowsPowerShell\\v1.0\\powershell.exe"),
    /** Pause between key presses, in milliseconds. */
    private val keyDelay: Int = 12,
) : AutoTyper {
    override fun isAvailable() = powershell.isFile

    override fun prepare() = if (isAvailable()) AutoTyper.Result.OK else AutoTyper.Result.UNAVAILABLE

    override fun type(actions: List<Action>): AutoTyper.Result {
        val script = script(actions).toByteArray(Charsets.UTF_8)
        val result = commands.run(WindowsQuickUnlock.POWERSHELL, script, interactive = true)
        script.fill(0)
        val (code, output) = result ?: return AutoTyper.Result.UNAVAILABLE
        val ok = code == 0 && String(output, Charsets.UTF_8).trim().lines().lastOrNull()?.trim() == "ok"
        output.fill(0)
        return if (ok) AutoTyper.Result.OK else AutoTyper.Result.UNAVAILABLE
    }

    /** The PowerShell script: the C# helper, then one call per key, on one line (PowerShell reads standard input line by line). */
    fun script(actions: List<Action>): String {
        val calls = StringBuilder()
        fun pause() = calls.append("[System.Threading.Thread]::Sleep($keyDelay); ")
        fun key(vk: Int, up: Boolean, extended: Boolean = false) =
            calls.append("\$ok = [SaveKeyInput]::Key($vk, $${up}, $${extended}) -and \$ok; ")
        fun modifiers(set: Set<Modifier>, up: Boolean) =
            (if (up) set.reversed() else set.toList()).forEach { key(vk(it), up) }
        fun text(s: String) {
            var i = 0
            while (i < s.length) {
                when (val c = s[i]) {
                    '\n' -> { key(0x0D, false); key(0x0D, true) }
                    '\t' -> { key(0x09, false); key(0x09, true) }
                    '\r' -> {}
                    else -> calls.append("\$ok = [SaveKeyInput]::Unit(${c.code}) -and \$ok; ")
                }
                pause()
                i++
            }
        }
        for (a in actions) {
            when (a) {
                is Action.Text -> text(a.text)
                is Action.Key -> {
                    modifiers(a.modifiers, up = false)
                    val (vk, extended) = vk(a.key)
                    key(vk, false, extended)
                    key(vk, true, extended)
                    modifiers(a.modifiers, up = true)
                    pause()
                }
                is Action.Chord -> {
                    modifiers(a.modifiers, up = false)
                    calls.append("\$vk = [SaveKeyInput]::Vk(${a.char.code}); ")
                    calls.append("\$ok = [SaveKeyInput]::Key(\$vk, \$false, \$false) -and [SaveKeyInput]::Key(\$vk, \$true, \$false) -and \$ok; ")
                    modifiers(a.modifiers, up = true)
                    pause()
                }
                is Action.Delay -> calls.append("[System.Threading.Thread]::Sleep(${a.millis.coerceIn(0, 10_000)}); ")
            }
        }
        return "Add-Type -TypeDefinition '$HELPER'; \$ok = \$true; $calls if (\$ok) { 'ok' } else { 'failed' }\r\n"
    }

    private fun vk(m: Modifier) = when (m) {
        Modifier.SHIFT -> 0x10
        Modifier.CTRL -> 0x11
        Modifier.ALT -> 0x12
    }

    /** The virtual key, and whether it is one of the extended keys (arrows, Home, Insert…), which need saying so. */
    private fun vk(k: SpecialKey): Pair<Int, Boolean> = when (k) {
        SpecialKey.TAB -> 0x09 to false
        SpecialKey.ENTER -> 0x0D to false
        SpecialKey.SPACE -> 0x20 to false
        SpecialKey.BACKSPACE -> 0x08 to false
        SpecialKey.ESCAPE -> 0x1B to false
        SpecialKey.DELETE -> 0x2E to true
        SpecialKey.INSERT -> 0x2D to true
        SpecialKey.UP -> 0x26 to true
        SpecialKey.DOWN -> 0x28 to true
        SpecialKey.LEFT -> 0x25 to true
        SpecialKey.RIGHT -> 0x27 to true
        SpecialKey.HOME -> 0x24 to true
        SpecialKey.END -> 0x23 to true
        SpecialKey.PAGE_UP -> 0x21 to true
        SpecialKey.PAGE_DOWN -> 0x22 to true
        else -> (0x70 + k.name.removePrefix("F").toInt() - 1) to false
    }

    private companion object {
        /** SendInput, from C#: KEYBDINPUT inside INPUT's union, sized for 32- and 64-bit Windows. In single quotes for PowerShell. */
        const val HELPER =
            "using System; using System.Runtime.InteropServices; " +
                "public static class SaveKeyInput { " +
                "[StructLayout(LayoutKind.Sequential)] struct KEYBDINPUT { public ushort wVk; public ushort wScan; public uint dwFlags; public uint time; public IntPtr dwExtraInfo; } " +
                "[StructLayout(LayoutKind.Sequential)] struct MOUSEINPUT { public int dx; public int dy; public uint mouseData; public uint dwFlags; public uint time; public IntPtr dwExtraInfo; } " +
                "[StructLayout(LayoutKind.Explicit)] struct UNION { [FieldOffset(0)] public MOUSEINPUT mi; [FieldOffset(0)] public KEYBDINPUT ki; } " +
                "[StructLayout(LayoutKind.Sequential)] struct INPUT { public uint type; public UNION u; } " +
                "[DllImport(\"user32.dll\", SetLastError = true)] static extern uint SendInput(uint n, INPUT[] inputs, int size); " +
                "[DllImport(\"user32.dll\")] static extern short VkKeyScanW(char c); " +
                "static bool Send(ushort vk, ushort scan, uint flags) { INPUT i = new INPUT(); i.type = 1; i.u.ki.wVk = vk; i.u.ki.wScan = scan; i.u.ki.dwFlags = flags; " +
                "return SendInput(1, new INPUT[] { i }, Marshal.SizeOf(typeof(INPUT))) == 1; } " +
                "public static bool Key(int vk, bool up, bool extended) { return Send((ushort)vk, 0, (up ? 2u : 0u) | (extended ? 1u : 0u)); } " +
                "public static bool Unit(int u) { return Send(0, (ushort)u, 4u) && Send(0, (ushort)u, 6u); } " +
                "public static int Vk(int c) { return VkKeyScanW((char)c) & 0xff; } }"
    }
}
