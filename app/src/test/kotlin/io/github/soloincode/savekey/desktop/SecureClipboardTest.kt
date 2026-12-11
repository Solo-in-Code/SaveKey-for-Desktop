// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.ClipboardAccess
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FakeClipboard : ClipboardAccess {
    var text: String? = null
    override fun set(text: String) { this.text = text }
    override fun get(): String? = text
}

class SecureClipboardTest {
    private val scope = CoroutineScope(Dispatchers.Default)

    @After
    fun stop() = scope.cancel()

    @Test
    fun clearsAfterTheTimeout() {
        val fake = FakeClipboard()
        val clipboard = SecureClipboard(scope, fake, timeoutSeconds = 1)
        clipboard.copy("s3cret", "Password")
        assertEquals("s3cret", fake.text)
        assertEquals(1, clipboard.copied!!.secondsLeft)
        Thread.sleep(1600)
        assertEquals("", fake.text)
        assertNull(clipboard.copied)
    }

    @Test
    fun leavesSomethingCopiedSinceAlone() {
        val fake = FakeClipboard()
        val clipboard = SecureClipboard(scope, fake, timeoutSeconds = 60)
        clipboard.copy("s3cret", "Password")
        fake.set("something else")
        clipboard.clearNow()
        assertEquals("something else", fake.text)
    }

    @Test
    fun clearNowClearsAtOnce() {
        val fake = FakeClipboard()
        val clipboard = SecureClipboard(scope, fake, timeoutSeconds = 60)
        clipboard.copy("s3cret", "Password")
        clipboard.clearNow()
        assertEquals("", fake.text)
        assertNull(clipboard.copied)
    }
}
