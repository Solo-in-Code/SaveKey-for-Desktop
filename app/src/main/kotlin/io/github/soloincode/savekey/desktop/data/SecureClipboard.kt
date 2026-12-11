// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

/** The system clipboard, behind an interface so tests can use their own. */
interface ClipboardAccess {
    fun set(text: String)
    fun get(): String?
}

object SystemClipboard : ClipboardAccess {
    private val clipboard get() = Toolkit.getDefaultToolkit().systemClipboard

    override fun set(text: String) = clipboard.setContents(StringSelection(text), null)

    override fun get(): String? = try {
        clipboard.getData(DataFlavor.stringFlavor) as? String
    } catch (_: Exception) {
        null
    }
}

/**
 * Copies a value and clears the clipboard after [timeoutSeconds] (0 = never), as on Android and
 * iPhone, but only if it still holds that value: something copied since is left alone.
 */
class SecureClipboard(
    private val scope: CoroutineScope,
    private val clipboard: ClipboardAccess = SystemClipboard,
    var timeoutSeconds: Int = 60,
) {
    /** What was copied and how many seconds are left; null when nothing is pending. */
    data class Copied(val label: String, val secondsLeft: Int?)

    var copied by mutableStateOf<Copied?>(null)
        private set

    private var value: String? = null
    private var job: Job? = null

    fun copy(text: String, label: String) {
        job?.cancel()
        clipboard.set(text)
        value = text
        val timeout = timeoutSeconds
        if (timeout <= 0) {
            copied = Copied(label, null)
            return
        }
        copied = Copied(label, timeout)
        // Waits before each change: a countdown stopped by clearNow() or a new copy ends at its
        // wait and changes nothing after that.
        job = scope.launch {
            for (left in timeout - 1 downTo 1) {
                delay(1000)
                copied = Copied(label, left)
            }
            delay(1000)
            clearNow()
        }
    }

    /** Clears the copied value now (the "Clear now" button, and locking). */
    fun clearNow() {
        job?.cancel()
        job = null
        if (value != null && clipboard.get() == value) clipboard.set("")
        value = null
        copied = null
    }
}
