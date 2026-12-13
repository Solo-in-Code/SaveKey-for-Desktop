// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Restoring a previous version and duplicating an entry, as on iPhone. */
class EntryVersionsTest {
    private fun entry(): KPEntry = KPEntry().apply {
        title = "Mail"
        userName = "alex"
        password = "one"
        tags = listOf("work")
        setValue("1234", "PIN", protected = true)
        times.lastModification = Instant.ofEpochSecond(1_700_000_000)
    }

    @Test
    fun restoringAVersionKeepsTheCurrentOneInHistory() {
        val e = entry()
        e.backupToHistory(maxItems = 10)
        e.password = "two"
        e.removeField("PIN")
        e.times.lastModification = Instant.ofEpochSecond(1_700_000_100)
        val old = e.history.first()

        e.backupToHistory(maxItems = 10)
        e.restore(from = old)

        assertEquals("one", e.password)
        assertEquals("1234", e.value("PIN"))
        assertTrue(e.field("PIN")!!.isProtected)
        assertEquals(listOf("one", "two"), e.history.map { it.password })
        assertTrue("restoring is a change", e.times.lastModification.isAfter(Instant.ofEpochSecond(1_700_000_100)))
        // The fields are copies: editing the restored entry leaves the version as it was.
        e.password = "three"
        assertEquals("one", old.password)
    }

    @Test
    fun duplicateIsANewEntryWithoutHistory() {
        val e = entry()
        e.backupToHistory(maxItems = 10)
        val parent = KPGroup(name = "General").apply { add(e) }

        val dup = e.duplicate("Mail (copy)")
        parent.add(dup)

        assertNotEquals(e.uuid, dup.uuid)
        assertEquals("Mail (copy)", dup.title)
        assertEquals("alex", dup.userName)
        assertEquals("1234", dup.value("PIN"))
        assertEquals(listOf("work"), dup.tags)
        assertTrue(dup.history.isEmpty())
        assertEquals("Mail", e.title)
        assertEquals(2, parent.entries.size)
        dup.password = "changed"
        assertEquals("one", e.password)
        assertNull(dup.previousParentGroup)
    }
}
