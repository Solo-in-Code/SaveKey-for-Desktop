// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.CustomDataItem
import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.DatabaseSettings
import io.github.soloincode.savekey.core.XNode
import io.github.soloincode.savekey.desktop.data.AutoTypeChoice
import io.github.soloincode.savekey.desktop.data.AutoTypeChoice.Mode
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** How Fill types an entry, kept where other KeePass apps keep it (or ignore it). */
class AutoTypeChoiceTest {
    private val db = Database.create("Test", DatabaseSettings())

    @Test
    fun twoPagesIsSaveKeysOwnCustomDataAndKeepsOthers() {
        val e = db.createEntry(db.root).apply { customData = listOf(CustomDataItem("KPXC_BROWSER_HIDE", "true")) }
        assertEquals(Mode.ONE_PAGE, AutoTypeChoice.of(e).mode)
        AutoTypeChoice(Mode.TWO_PAGES).applyTo(e)
        assertEquals(Mode.TWO_PAGES, AutoTypeChoice.of(e).mode)
        assertEquals(listOf("KPXC_BROWSER_HIDE", "SaveKey.AutoType"), e.customData.map { it.key })
        AutoTypeChoice(Mode.ONE_PAGE).applyTo(e)
        assertEquals(listOf("KPXC_BROWSER_HIDE"), e.customData.map { it.key })
        assertNull(e.autoType)
    }

    @Test
    fun anOwnSequenceIsKeePasssDefaultSequenceInItsPlace() {
        // KeePassXC's: a window association after the settings.
        val e = db.createEntry(db.root).apply {
            autoType = XNode("AutoType", children = listOf(XNode("Enabled", "True"), XNode("DataTransferObfuscation", "0"),
                XNode("Association", children = listOf(XNode("Window", "Login*"), XNode("KeystrokeSequence", "")))))
        }
        AutoTypeChoice(Mode.OWN, " {USERNAME}{ENTER}{DELAY 3000}{PASSWORD}{ENTER} ").applyTo(e)
        assertEquals(listOf("Enabled", "DataTransferObfuscation", "DefaultSequence", "Association"), e.autoType!!.children.map { it.name })
        assertEquals(AutoTypeChoice(Mode.OWN, "{USERNAME}{ENTER}{DELAY 3000}{PASSWORD}{ENTER}"), AutoTypeChoice.of(e))
        assertEquals("{USERNAME}{ENTER}{DELAY 3000}{PASSWORD}{ENTER}", AutoTypeSequence.sequenceFor(e))
        // Two pages takes its place; the association stays.
        AutoTypeChoice(Mode.TWO_PAGES).applyTo(e)
        assertEquals(listOf("Enabled", "DataTransferObfuscation", "Association"), e.autoType!!.children.map { it.name })
    }

    @Test
    fun anEmptyOwnSequenceIsOnePage() {
        val e = db.createEntry(db.root)
        AutoTypeChoice(Mode.OWN, "  ").applyTo(e)
        assertNull(e.autoType)
        assertEquals(Mode.ONE_PAGE, AutoTypeChoice.of(e).mode)
        // Set by KeePassXC: read as own.
        e.autoType = XNode("AutoType", children = listOf(XNode("Enabled", "True"), XNode("DefaultSequence", "{PASSWORD}{ENTER}")))
        assertEquals(AutoTypeChoice(Mode.OWN, "{PASSWORD}{ENTER}"), AutoTypeChoice.of(e))
    }
}
