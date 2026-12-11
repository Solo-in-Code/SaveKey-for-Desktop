// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.core

/**
 * A top-level folder SaveKey gives a meaning to, found by name in any of its languages (as on
 * iPhone): "Banking" holds payment cards, "Notes" holds secure notes.
 */
class SpecialFolder(private val names: Set<String>, val iconID: Int) {
    /** The folder, if the database has one ([ownName] is its name in the app's language). */
    fun find(db: Database, ownName: String): KPGroup? {
        val own = ownName.trim().lowercase()
        return db.root.groups.firstOrNull {
            val name = it.name.trim().lowercase()
            (name in names || name == own) && !db.isInRecycleBin(it)
        }
    }

    fun findOrCreate(db: Database, ownName: String): KPGroup =
        find(db, ownName) ?: db.createGroup(ownName, db.root).also { it.iconID = iconID }

    /** True if [group] is the folder or inside it. */
    fun contains(group: KPGroup, db: Database, ownName: String): Boolean {
        val folder = find(db, ownName) ?: return false
        return group === folder || group.isDescendantOf(folder)
    }

    /** True if the entry is stored in the folder (or a folder inside it). */
    fun contains(entry: KPEntry, db: Database, ownName: String): Boolean {
        val parent = entry.parent ?: return false
        return contains(parent, db, ownName)
    }

    companion object {
        /** Where new cards go: the Banking folder (standard icon 37, a credit card). */
        val BANKING = SpecialFolder(
            setOf(
                "banking", "homebanking", "home banking", "bank", "banks", "banco", "bancos", "finance", "finances",
                "finanças", "financas", "cards", "cartões", "cartoes", "banken", "finanzen", "karten", "banca",
                "banche", "finanza", "carte", "banque", "banques", "cartes", "finanzas", "tarjetas",
                "økonomi", "kort", "bankkort",
            ),
            iconID = 37,
        )

        /**
         * The Notes folder: entries in it are notes, edited and shown without the login and one-time
         * password parts (they still appear for an entry that has them, so nothing is hidden).
         * Standard icon 7 (notepad).
         */
        val NOTES = SpecialFolder(
            setOf(
                "notes", "note", "secure notes", "secure note", "notas", "nota", "notas seguras",
                "notizen", "notiz", "sichere notizen", "note sicure", "notes sécurisées",
                "notater", "notat", "sikre notater", "sikre notat",
            ),
            iconID = 7,
        )
    }
}

/** True if the entry has anything to sign in with: username, password, URL or one-time password. */
val KPEntry.hasCredentials: Boolean
    get() = userName.isNotEmpty() || password.isNotEmpty() || url.isNotEmpty() || OTPConfig.from(this) != null
