// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop

import io.github.soloincode.savekey.core.Database
import io.github.soloincode.savekey.core.XNode
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action.Chord
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action.Delay
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action.Key
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Action.Text
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier.ALT
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier.CTRL
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.Modifier.SHIFT
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey.ENTER
import io.github.soloincode.savekey.desktop.data.AutoTypeSequence.SpecialKey.TAB
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** KeePass's auto-type syntax, as KeePass and KeePassXC write it. */
class AutoTypeSequenceTest {
    private val db = Database.create("Home")
    private val entry = db.createEntry(db.root).apply {
        title = "Mail"
        userName = "ada"
        password = "p{a}ss+word~"
        url = "https://mail.example.com"
        setValue("1234", "PIN", protected = true)
    }

    @Test
    fun defaultSequence() {
        assertEquals("{USERNAME}{TAB}{PASSWORD}{ENTER}", AutoTypeSequence.sequenceFor(entry))
        assertEquals(
            listOf(Text("ada"), Key(TAB), Text("p{a}ss+word~"), Key(ENTER)),
            AutoTypeSequence.actions(AutoTypeSequence.DEFAULT, entry),
        )
    }

    @Test
    fun valuesAreTypedAsTheyAreNeverReadAsSyntax() {
        assertEquals(listOf(Text("p{a}ss+word~")), AutoTypeSequence.actions("{PASSWORD}", entry))
    }

    @Test
    fun keysCountsDelaysAndFields() {
        assertEquals(
            listOf(Text("ada"), Key(TAB), Key(TAB), Delay(250), Text("1234"), Key(ENTER)),
            AutoTypeSequence.actions("{USERNAME}{TAB 2}{DELAY 250}{S:PIN}~", entry),
        )
        assertEquals(listOf(Text("Mail https://mail.example.com")), AutoTypeSequence.actions("{TITLE} {URL}", entry))
    }

    @Test
    fun modifiersAndEscapedCharacters() {
        assertEquals(listOf(Chord('a', setOf(CTRL)), Key(TAB, setOf(SHIFT)), Chord('x', setOf(CTRL, ALT))),
            AutoTypeSequence.actions("^a+{TAB}^%x", entry))
        assertEquals(listOf(Text("1+1=2 {ok} 50% ~^()[]")), AutoTypeSequence.actions("1{+}1=2 {{}ok{}} 50{%} {~}{^}{(}{)}{[}{]}", entry))
        assertEquals("unknown placeholders are typed as written", listOf(Text("{NOPE}")), AutoTypeSequence.actions("{NOPE}", entry))
    }

    @Test
    fun entryAndGroupSettings() {
        val group = db.createGroup("Work", db.root)
        val e = db.createEntry(group)
        group.defaultAutoTypeSequence = "{PASSWORD}{ENTER}"
        assertEquals("{PASSWORD}{ENTER}", AutoTypeSequence.sequenceFor(e))
        e.autoType = XNode("AutoType", children = listOf(XNode("Enabled", "True"), XNode("DefaultSequence", "{USERNAME}{ENTER}")))
        assertEquals("{USERNAME}{ENTER}", AutoTypeSequence.sequenceFor(e))
        e.autoType = XNode("AutoType", children = listOf(XNode("Enabled", "False")))
        assertNull("off for the entry", AutoTypeSequence.sequenceFor(e))
        e.autoType = null
        db.root.enableAutoType = false
        assertNull("off for a group it is in", AutoTypeSequence.sequenceFor(e))
    }
}
