// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConflictsTest {
    /** The iPhone app's test, plus InLines' conflict copies. */
    @Test
    fun conflictCopyNames() {
        val name = "Passwords.kdbx"
        val copies = listOf(
            "Passwords.kdbx.conflict1", "Passwords.kdbx.conflict12", "Passwords.conflict1.kdbx",
            "Passwords.kdbx..path1", "Passwords.kdbx.path2", "Passwords.kdbx.2025-11-24-conflict1",
            "Passwords.sync-conflict-20251124-101530-ABCDEF7.kdbx",
            "Passwords (Alex's conflicted copy 2025-11-24).kdbx",
            "Passwords (conflicted copy 2025-11-24 101530).kdbx",
            "Passwords (Konfliktkopie von Alex 2025-11-24).kdbx",
            "Passwords (conflict 1a2b3c4d 9f8e7d6c).kdbx",
        )
        for (c in copies) assertTrue(c, SyncConflictCopies.isConflictCopy(c, name))
        val others = listOf(
            "Passwords.kdbx", "Passwords.old.kdbx", "Passwords 2.kdbx", "Passwords (1).kdbx",
            "Other.kdbx.conflict1", "Passwords_2025-11-24.kdbx", "Passwords.kdbx.bak", "Passwords.key",
            "Other (conflict 1a2b3c4d 9f8e7d6c).kdbx",
        )
        for (o in others) assertFalse(o, SyncConflictCopies.isConflictCopy(o, name))
        assertTrue(SyncConflictCopies.isConflictCopy("vault.sync-conflict-20251124-101530-ABCDEF7", "vault"))
        assertFalse(SyncConflictCopies.isConflictCopy("anything", ""))
    }
}
