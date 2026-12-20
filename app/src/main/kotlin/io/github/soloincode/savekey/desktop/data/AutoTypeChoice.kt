// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.data

import io.github.soloincode.savekey.core.CustomDataItem
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.XNode
import java.time.Instant

/**
 * How Fill types an entry, chosen in its editor (Desktop only: the phones fill through the system).
 *
 * - [Mode.ONE_PAGE]: the sequence of the entry's group, or KeePass's default
 *   ({USERNAME}{TAB}{PASSWORD}{ENTER}), for pages with both fields.
 * - [Mode.TWO_PAGES]: Fill types the username and Enter; the next Fill, on the password page, the
 *   password and Enter. Kept in the entry's CustomData (`SaveKey.AutoType` = `TwoPages`), which other
 *   KeePass apps keep and ignore.
 * - [Mode.OWN]: the entry's own KeePass sequence, its AutoType `DefaultSequence`, which KeePass and
 *   KeePassXC follow too.
 */
data class AutoTypeChoice(val mode: Mode, val sequence: String = "") {
    enum class Mode { ONE_PAGE, TWO_PAGES, OWN }

    /** Writes this choice into [entry]; an own sequence left empty counts as one page. */
    fun applyTo(entry: KPEntry) {
        val others = entry.customData.filter { it.key != KEY }
        entry.customData = if (mode == Mode.TWO_PAGES) others + CustomDataItem(KEY, TWO_PAGES, Instant.now()) else others
        val own = sequence.trim().takeIf { mode == Mode.OWN && it.isNotEmpty() }
        val node = entry.autoType ?: if (own == null) return else XNode("AutoType").also {
            it.children += XNode("Enabled", "True")
            it.children += XNode("DataTransferObfuscation", "0")
            entry.autoType = it
        }
        node.children.removeAll { it.name == "DefaultSequence" }
        if (own != null) {
            // KeePass's order: Enabled, DataTransferObfuscation, DefaultSequence, then the window associations.
            val at = node.children.indexOfFirst { it.name == "Association" }.takeIf { it >= 0 } ?: node.children.size
            node.children.add(at, XNode("DefaultSequence", own))
        }
    }

    companion object {
        const val KEY = "SaveKey.AutoType"
        const val TWO_PAGES = "TwoPages"

        /** The entry's own sequence (set here, in KeePass or in KeePassXC), if it has one. */
        fun ownSequence(entry: KPEntry): String? =
            entry.autoType?.child("DefaultSequence")?.text?.trim()?.takeIf { it.isNotEmpty() }

        fun of(entry: KPEntry): AutoTypeChoice {
            if (entry.customData.any { it.key == KEY && it.value == TWO_PAGES }) return AutoTypeChoice(Mode.TWO_PAGES)
            return ownSequence(entry)?.let { AutoTypeChoice(Mode.OWN, it) } ?: AutoTypeChoice(Mode.ONE_PAGE)
        }
    }
}
