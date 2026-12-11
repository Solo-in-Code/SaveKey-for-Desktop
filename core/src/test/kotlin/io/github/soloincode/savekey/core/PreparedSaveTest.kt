// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PreparedSaveTest {
    /** A save writes the database as it was when prepared, whatever happens to it afterwards. */
    @Test
    fun editsAfterPrepareAreNotInThatSave() {
        val db = Database.create("Prepared", DatabaseSettings(kdf = KdfParameters.Aes(1000, SecureRandom.bytes(32))))
        val e = db.createEntry(db.root)
        e.title = "Before"
        val key = CompositeKey.of("pw", null)
        val prepared = Kdbx.prepareSave(db, key)
        e.title = "After"
        db.createEntry(db.root).title = "Added later"
        val reopened = Kdbx.open(prepared.bytes(), key)
        assertEquals(listOf("Before"), reopened.allEntries.map { it.title })
        // The next save has the edits.
        assertEquals(setOf("After", "Added later"), Kdbx.open(Kdbx.save(db, key), key).allEntries.map { it.title }.toSet())
    }
}
