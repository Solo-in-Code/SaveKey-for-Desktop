// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.desktop.data.UnlockError
import io.github.soloincode.savekey.desktop.data.UnlockFailure
import io.github.soloincode.savekey.desktop.data.Unlocker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UnlockerTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun fixture(name: String): File =
        tmp.newFile(name).apply { writeBytes(UnlockerTest::class.java.getResourceAsStream("/$name")!!.readBytes()) }

    private fun error(result: Result<*>) = (result.exceptionOrNull() as UnlockFailure).error

    @Test
    fun opensWithThePassword() {
        assertTrue(Unlocker.open(fixture("test4_argon2id.kdbx"), "password", null).isSuccess)
    }

    @Test
    fun aWrongPasswordSaysSo() {
        assertEquals(UnlockError.Wrong, error(Unlocker.open(fixture("test4_argon2id.kdbx"), "nope", null)))
    }

    /** test4_blankpass has an empty password with its key file: no password typed must work too. */
    @Test
    fun aKeyFileWithoutPasswordAlsoTriesTheEmptyPassword() {
        assertTrue(Unlocker.open(fixture("test4_blankpass.kdbx"), "", fixture("test4.key")).isSuccess)
    }

    @Test
    fun aMissingFileIsUnreachable() {
        assertEquals(UnlockError.Unreachable, error(Unlocker.open(File(tmp.root, "gone.kdbx"), "password", null)))
    }

    @Test
    fun aFileThatIsNotKeePassSaysSo() {
        val file = tmp.newFile("x.kdbx").apply { writeText("hello, this is not a database") }
        assertEquals(UnlockError.NotKeePass, error(Unlocker.open(file, "password", null)))
    }
}
